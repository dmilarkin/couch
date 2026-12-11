package app.couch.tv.data

import android.util.JsonReader
import android.util.JsonToken
import app.couch.tv.CouchApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit
import org.json.JSONObject

/**
 * Downloads the provider's whole catalog into the local database. The JSON for a big
 * provider can be 30+ MB, so it's saved to a file, then parsed as a stream and written in batches.
 */
class CatalogSync(private val app: CouchApp) {

    companion object {
        /** Raise this when the title parser changes so every library is re-read once. */
        const val CATALOG_VERSION = 2

        // Share of the progress bar for movies, series and channels.
        val STEP_START = listOf(0f, 0.5f, 0.8f)
        val STEP_WEIGHT = listOf(0.5f, 0.3f, 0.2f)
    }

    data class State(
        val running: Boolean = false,
        val stage: String = "",
        val movies: Int = 0,
        val series: Int = 0,
        val live: Int = 0,
        val error: String? = null,
        val warning: String? = null,
        val finishedAt: Long = 0L,
        /** Which part is loading: 1 movies, 2 series, 3 channels (0 while signing in). */
        val step: Int = 0,
        /** Download progress of the current part. size is -1 when the provider doesn't say. */
        val bytes: Long = 0L,
        val size: Long = -1L,
        /** Saving progress of the current part (titles saved out of the total in the download). */
        val done: Int = 0,
        val total: Int = 0,
    ) {
        /** The whole update as 0..1. Movies are the biggest part, channels the smallest. */
        val fraction: Float
            get() {
                if (!running || step == 0) return 0f
                val part = when {
                    total > 0 -> 0.4f + 0.6f * (done.toFloat() / total).coerceIn(0f, 1f)
                    size > 0 -> 0.4f * (bytes.toFloat() / size).coerceIn(0f, 1f)
                    // Unknown size: creep forward with each megabyte so it never looks frozen.
                    bytes > 0 -> 0.4f * (bytes / 1_048_576f).let { it / (it + 25f) }
                    else -> 0f
                }
                val start = STEP_START.getOrElse(step - 1) { 0f }
                val weight = STEP_WEIGHT.getOrElse(step - 1) { 0f }
                return (start + weight * part).coerceIn(0f, 0.99f)
            }

        val percent: Int get() = (fraction * 100).toInt()

        /** One line for screens: "Downloading movies · 42 MB" or "Saving movies · 12,000 of 31,245". */
        val detail: String
            get() = when {
                !running -> stage
                total > 0 -> "$stage · %,d of %,d".format(done.coerceAtMost(total), total)
                bytes > 0 && size > 0 -> "$stage · %d of %d MB".format(bytes / 1_048_576, size / 1_048_576)
                bytes > 0 -> "$stage · %d MB".format(bytes / 1_048_576)
                else -> stage
            }
    }

    private var countItems = true

    /** Live channels whose programmes the provider records (catch-up), with how many days. */
    private val archive = HashMap<String, Int>()

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state
    private var job: Job? = null

    fun start() {
        if (job?.isActive == true) return
        job = app.scope.launch(app.background) {
            try {
                run()
            } catch (e: Exception) {
                _state.update { it.copy(running = false, error = e.message ?: e.javaClass.simpleName) }
            }
        }
    }

    private suspend fun run() {
        val creds = app.prefs.config.value.creds() ?: return
        // Separate client with patient timeouts: the catalog can be tens of megabytes.
        val client = app.http.newBuilder()
            .readTimeout(3, TimeUnit.MINUTES)
            .retryOnConnectionFailure(true)
            .build()
        val x = Xtream(client, creds)
        _state.value = State(running = true, stage = "Signing in")
        app.prefs.account = x.login()
        val syncId = System.currentTimeMillis()
        val plan = listOf(
            Triple("movie", "get_vod_categories", "get_vod_streams"),
            Triple("series", "get_series_categories", "get_series"),
            Triple("live", "get_live_categories", "get_live_streams"),
        )
        val incomplete = mutableListOf<String>()
        for ((i, step) in plan.withIndex()) {
            val (kind, catAction, listAction) = step
            _state.update { it.copy(stage = "Loading ${label(kind)}", step = i + 1, bytes = 0, size = -1, done = 0, total = 0) }
            if (kind == "live") archive.clear()
            val cfg = app.prefs.config.value
            val cats = x.categories(catAction).mapIndexed { i, (id, name) ->
                Category(kind, id, name, TitleParser.categoryLang(name), i, TitleParser.isAdult(name))
            }
            app.db.categories().clear(kind)
            app.db.categories().upsert(cats)
            if (loadKind(x, kind, listAction, cats, syncId, cfg)) {
                // Only forget titles the provider removed when we know we got the full list.
                app.db.items().deleteStale(kind, syncId)
            } else {
                incomplete += label(kind)
            }
            if (kind != "live") mergeUndated(kind)
        }
        repairProgress()
        app.prefs.catalogVersion = CATALOG_VERSION
        app.db.cache().prune(System.currentTimeMillis() - 30L * 24 * 3600_000)
        app.prefs.lastSync = System.currentTimeMillis()
        val warning = if (incomplete.isEmpty()) {
            null
        } else {
            "Some ${incomplete.joinToString(" and ")} didn't download because the provider kept dropping the connection. " +
                "Everything else works. Refresh the library later to fill the gaps."
        }
        _state.update {
            it.copy(running = false, stage = "Done", error = null, warning = warning, finishedAt = System.currentTimeMillis())
        }
    }

    /**
     * Gets one kind of content (movies, series or channels). Returns true if the full list arrived.
     *
     * Step 1 downloads the whole list to a file at full network speed and only then reads it, so a
     * slow TV database never stalls the transfer (stalled transfers are what make providers hang up).
     * Step 2, if the provider still cuts the big download, fetches one category at a time instead.
     */
    private suspend fun loadKind(
        x: Xtream,
        kind: String,
        action: String,
        cats: List<Category>,
        syncId: Long,
        cfg: Config,
    ): Boolean {
        val catMap = cats.associateBy { it.id }
        val file = File(app.cacheDir, "sync-$kind.json")
        try {
            for (attempt in 1..3) {
                try {
                    val again = if (attempt > 1) " (attempt $attempt of 3)" else ""
                    _state.update { it.copy(stage = "Downloading ${label(kind)}$again", bytes = 0, size = -1, done = 0, total = 0) }
                    x.downloadTo(file, action) { got, size -> _state.update { it.copy(bytes = got, size = size) } }
                    _state.update { it.copy(stage = "Saving ${label(kind)}") }
                    val (count, tags) = scan(file, wantTags = kind != "live")
                    _state.update { it.copy(total = count, done = 0) }
                    countItems = true
                    importFile(file, kind, catMap, syncId, cfg, 0, tags)
                    return true
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    delay(2_000L * attempt)
                }
            }

            val wanted = cats.filter { cfg.showAdult || !it.adult }
            if (wanted.isEmpty()) return false
            var total = 0
            var failed = 0
            countItems = false
            wanted.forEachIndexed { i, cat ->
                _state.update {
                    it.copy(stage = "Loading ${label(kind)} one category at a time", done = i, total = wanted.size, bytes = 0, size = -1)
                }
                var ok = false
                for (attempt in 1..3) {
                    try {
                        x.downloadTo(file, action, mapOf("category_id" to cat.id))
                        total = importFile(file, kind, catMap, syncId, cfg, total)
                        ok = true
                        break
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        delay(1_500L * attempt)
                    }
                }
                if (!ok) failed++
            }
            return failed == 0
        } finally {
            file.delete()
        }
    }

    /**
     * Finds tags this provider puts in front of many titles ("XY - Title"), beyond the well-known
     * ones like NF or AMZN. A tag counts once it's on at least 25 titles, so a real title like
     * "AI: Artificial Intelligence" is never mistaken for one.
     */
    private fun scan(file: File, wantTags: Boolean): Pair<Int, Set<String>> {
        val counts = HashMap<String, Int>()
        var total = 0
        try {
            JsonReader(InputStreamReader(BufferedInputStream(FileInputStream(file), 64 * 1024), Charsets.UTF_8)).use { r ->
                r.isLenient = true
                if (r.peek() != JsonToken.BEGIN_ARRAY) return 0 to emptySet()
                r.beginArray()
                while (r.hasNext()) {
                    if (r.peek() != JsonToken.BEGIN_OBJECT) {
                        r.skipValue()
                        continue
                    }
                    r.beginObject()
                    while (r.hasNext()) {
                        if (r.nextName() == "name" && r.peek() == JsonToken.STRING) {
                            total++
                            val name = r.nextString()
                            if (wantTags) {
                                TitleParser.prefixTokens(name).forEach { t ->
                                    if (!TitleParser.isKnownTag(t)) counts[t] = (counts[t] ?: 0) + 1
                                }
                            }
                        } else {
                            r.skipValue()
                        }
                    }
                    r.endObject()
                }
            }
        } catch (e: Exception) {
            return total to emptySet()
        }
        val min = maxOf(25, total / 500)
        return total to counts.filter { it.value >= min }.keys
    }

    /**
     * "Dune (2021)" and plain "Dune" from another category should be one title. When an undated copy
     * matches exactly one dated title, it joins that one.
     */
    private suspend fun mergeUndated(kind: String) {
        val keys = app.db.items().keys(kind)
        val years = HashMap<String, MutableSet<Int>>()
        keys.forEach { if (it.year > 0 && it.search.isNotBlank()) years.getOrPut(it.search) { HashSet() }.add(it.year) }
        val updates = keys.filter { it.year == 0 && it.search.isNotBlank() }
            .mapNotNull { k -> years[k.search]?.singleOrNull()?.let { y -> k.id to "${k.search}|$y" } }
        if (updates.isEmpty()) return
        val db = app.db.openHelper.writableDatabase
        db.beginTransaction()
        try {
            updates.forEach { (id, gk) -> db.execSQL("UPDATE items SET groupKey = ? WHERE id = ?", arrayOf<Any?>(gk, id)) }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Movie resume points are stored per title group; when grouping improves, move them along. */
    private suspend fun repairProgress() {
        val progress = app.db.progress()
        for (p in progress.recent()) {
            if (p.kind != "movie" || p.upNext) continue
            val item = app.db.items().get(p.itemId) ?: continue
            val id = "mg:${item.groupKey}"
            if (id == p.id) continue
            val existing = progress.get(id)
            if (existing == null || existing.updatedAt < p.updatedAt) progress.upsert(p.copy(id = id))
            progress.delete(p.id)
        }
    }

    /** Reads a downloaded list and saves it in batches. Returns the running total for progress. */
    private suspend fun importFile(
        file: File,
        kind: String,
        catMap: Map<String, Category>,
        syncId: Long,
        cfg: Config,
        startCount: Int,
        tags: Set<String> = emptySet(),
    ): Int {
        var count = startCount
        if (file.length() == 0L) return count
        val batch = ArrayList<Item>(1000)
        JsonReader(InputStreamReader(BufferedInputStream(FileInputStream(file), 64 * 1024), Charsets.UTF_8)).use { reader ->
            reader.isLenient = true
            if (reader.peek() != JsonToken.BEGIN_ARRAY) {
                reader.skipValue()
                return count
            }
            reader.beginArray()
            while (reader.hasNext()) {
                if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                    reader.skipValue()
                    continue
                }
                val raw = reader.readFlatObject()
                val item = toItem(kind, raw, catMap, syncId, cfg, tags) ?: continue
                if (kind == "live" && raw["tv_archive"] == "1") archive[item.id] = raw["tv_archive_duration"]?.toIntOrNull()?.coerceAtLeast(1) ?: 1
                batch += item
                if (batch.size >= 500) {
                    app.db.items().upsert(ArrayList(batch))
                    count += batch.size
                    batch.clear()
                    report(kind, count)
                    // Steps aside while you're browsing, so the screen stays smooth.
                    app.yieldToBrowsing()
                }
            }
            reader.endArray()
        }
        if (batch.isNotEmpty()) {
            app.db.items().upsert(ArrayList(batch))
            count += batch.size
        }
        report(kind, count)
        if (kind == "live") {
            val o = JSONObject()
            archive.forEach { (k, v) -> o.put(k, v) }
            app.db.cache().put(CacheEntry("catchup", o.toString(), System.currentTimeMillis()))
        }
        return count
    }

    private fun report(kind: String, count: Int) {
        _state.update {
            val s = when (kind) {
                "movie" -> it.copy(movies = count)
                "series" -> it.copy(series = count)
                else -> it.copy(live = count)
            }
            if (countItems) s.copy(done = count) else s
        }
    }

    private fun label(kind: String) = when (kind) {
        "movie" -> "movies"
        "series" -> "series"
        else -> "live channels"
    }

    private fun toItem(
        kind: String,
        m: Map<String, String?>,
        cats: Map<String, Category>,
        syncId: Long,
        cfg: Config,
        tags: Set<String> = emptySet(),
    ): Item? {
        val idStr = (if (kind == "series") m["series_id"] else m["stream_id"]) ?: return null
        val sid = idStr.toLongOrNull() ?: return null
        val name = (m["name"] ?: m["title"])?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val catId = m["category_id"] ?: ""
        val cat = cats[catId]
        if (!cfg.showAdult && (m["is_adult"] == "1" || cat?.adult == true)) return null

        val p = TitleParser.parse(name, cat?.lang, tags)
        val year = p.year.takeIf { it > 0 }
            ?: TitleParser.yearFrom(m["year"])
            ?: TitleParser.yearFrom(m["releaseDate"])
            ?: TitleParser.yearFrom(m["release_date"])
            ?: TitleParser.yearFrom(m["releasedate"])
            ?: 0
        val genres = TitleParser.genres(m["genre"]).ifEmpty { TitleParser.genres(cat?.name) }
        val poster = (if (kind == "series") m["cover"] else m["stream_icon"])?.takeIf { it.startsWith("http") }
        val search = TitleParser.normalize(p.title)
        val lang = p.lang
        return Item(
            id = "$kind:$sid",
            kind = kind,
            streamId = sid,
            name = name,
            title = p.title,
            search = search,
            year = if (kind == "live") 0 else year,
            poster = poster,
            backdrop = m["backdrop_path"]?.takeIf { it.startsWith("http") },
            rating = TextTools.believableRating(TitleParser.rating(m["rating"], m["rating_5based"])),
            added = (m["added"] ?: m["last_modified"])?.toLongOrNull() ?: 0L,
            categoryId = catId,
            lang = lang,
            quality = p.quality ?: TitleParser.qualityFrom(cat?.name),
            genre = if (genres.isEmpty()) null else genres.joinToString(",", prefix = ",", postfix = ","),
            ext = m["container_extension"],
            plot = m["plot"]?.takeIf { it.isNotBlank() },
            // Copies of the same movie or series (other languages, 4K, Netflix-tagged...) share a groupKey.
            groupKey = if (kind != "live" && search.isNotBlank()) "$search|$year" else "$kind:$sid",
            num = m["num"]?.toIntOrNull() ?: 0,
            epgId = m["epg_channel_id"],
            tmdbId = (m["tmdb"] ?: m["tmdb_id"])?.takeIf { it.isNotBlank() && it != "0" },
            syncId = syncId,
            hidden = cfg.isHidden(kind, catId, lang),
        )
    }

    /** Re-applies the library filter to everything already downloaded. Quick: a few UPDATE statements. */
    suspend fun applyFilter() = withContext(Dispatchers.IO) {
        val cfg = app.prefs.config.value
        val db = app.db.openHelper.writableDatabase
        db.beginTransaction()
        try {
            db.execSQL("UPDATE items SET hidden = 0")
            val langs = cfg.hiddenLangs.filter { it != "?" }
            if (langs.isNotEmpty()) {
                db.execSQL(
                    "UPDATE items SET hidden = 1 WHERE lang IN (${langs.joinToString(",") { "?" }})",
                    langs.toTypedArray(),
                )
            }
            if (cfg.hiddenLangs.contains("?")) db.execSQL("UPDATE items SET hidden = 1 WHERE lang IS NULL")
            cfg.hiddenCats.groupBy({ it.substringBefore(':') }, { it.substringAfter(':') }).forEach { (kind, ids) ->
                ids.chunked(400).forEach { chunk ->
                    val args: Array<Any?> = (listOf<Any?>(kind) + chunk).toTypedArray()
                    db.execSQL(
                        "UPDATE items SET hidden = 1 WHERE kind = ? AND categoryId IN (${chunk.joinToString(",") { "?" }})",
                        args,
                    )
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        _state.update { it.copy(finishedAt = System.currentTimeMillis()) }
    }
}
