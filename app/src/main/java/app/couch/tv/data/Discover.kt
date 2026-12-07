package app.couch.tv.data

import app.couch.tv.CouchApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs

/** One Discover row: a live TMDB list, matched against your library. */
data class Shelf(
    val id: String,
    val title: String,
    /** TMDB naming: "movie" or "tv". */
    val type: String,
    /** TMDB endpoint, e.g. "trending/movie/week". */
    val path: String,
    val params: Map<String, String> = emptyMap(),
    val pages: Int = 3,
    val ttlHours: Long = 72,
    /** A studio row ("A24"): TMDB's company id is looked up by this name. */
    val studio: String? = null,
    val studioHint: Int = 0,
    /** Keep only titles with at least this Rotten Tomatoes score (needs an OMDb key). */
    val rtMin: Int = 0,
)

/**
 * Discover: trending lists, studio collections, best-of-genre and critics' picks. The lists come
 * from TMDB and change on their own (trending is weekly, "best of" follows the votes). Only titles
 * your provider actually has are shown, so everything in a row is playable.
 */
class Discover(private val app: CouchApp) {

    val enabled: Boolean get() = app.prefs.config.value.tmdbKey.isNotBlank()
    val hasRottenTomatoes: Boolean get() = app.prefs.config.value.omdbKey.isNotBlank()

    private fun best(minVotes: Int, vararg extra: Pair<String, String>): Map<String, String> =
        mapOf("sort_by" to "vote_average.desc", "vote_count.gte" to minVotes.toString()) + extra

    val shelves: List<Shelf> = listOf(
        Shelf("trending-movies", "Trending Movies This Week", "movie", "trending/movie/week", pages = 4, ttlHours = 12),
        Shelf("trending-tv", "Trending Series This Week", "tv", "trending/tv/week", pages = 4, ttlHours = 12),
        Shelf(
            "new-movies", "New Releases", "movie", "discover/movie",
            mapOf("sort_by" to "popularity.desc", "vote_count.gte" to "80", "primary_release_date.gte" to "{-200d}"),
            ttlHours = 24,
        ),
        Shelf("critics", "Critics' Favorites: Rotten Tomatoes 90%+", "movie", "movie/top_rated", pages = 8, ttlHours = 24 * 7, rtMin = 90),
        Shelf("a24", "Best of A24", "movie", "discover/movie", best(150), studio = "A24", studioHint = 41077),
        Shelf("neon", "Best of Neon", "movie", "discover/movie", best(100), studio = "NEON", studioHint = 90733),
        Shelf("ghibli", "Studio Ghibli", "movie", "discover/movie", best(100), studio = "Studio Ghibli", studioHint = 10342),
        Shelf("pixar", "Pixar", "movie", "discover/movie", best(300), studio = "Pixar", studioHint = 3),
        Shelf("blumhouse", "Blumhouse Horror", "movie", "discover/movie", best(300), studio = "Blumhouse Productions", studioHint = 3172),
        Shelf("docs", "Best Documentaries", "movie", "discover/movie", best(300, "with_genres" to "99")),
        Shelf("horror", "Best Horror", "movie", "discover/movie", best(1500, "with_genres" to "27")),
        Shelf("scifi", "Best Sci-Fi", "movie", "discover/movie", best(2500, "with_genres" to "878")),
        Shelf("thriller", "Best Thrillers", "movie", "discover/movie", best(2500, "with_genres" to "53")),
        Shelf("comedy", "Best Comedies", "movie", "discover/movie", best(2500, "with_genres" to "35")),
        Shelf("animation", "Best Animation", "movie", "discover/movie", best(1500, "with_genres" to "16")),
        Shelf("romance", "Best Romance", "movie", "discover/movie", best(1500, "with_genres" to "10749")),
        Shelf("war", "Best War Movies", "movie", "discover/movie", best(800, "with_genres" to "10752")),
        Shelf("classics", "Timeless Classics", "movie", "discover/movie", best(1500, "primary_release_date.lte" to "1979-12-31")),
        Shelf("top-tv", "Top Rated Series", "tv", "tv/top_rated", pages = 5),
        Shelf("docuseries", "Best Docuseries", "tv", "discover/tv", best(150, "with_genres" to "99")),
        Shelf("crime-tv", "Gripping Crime Series", "tv", "discover/tv", best(500, "with_genres" to "80")),
        Shelf("animated-tv", "Best Animated Series", "tv", "discover/tv", best(500, "with_genres" to "16")),
    )

    fun shelf(id: String): Shelf? = shelves.firstOrNull { it.id == id }

    /** A few rows for the home screen: trending always, plus two "best of" rows that change daily. */
    suspend fun homeRows(): List<Row> {
        if (!enabled) return emptyList()
        val day = Calendar.getInstance().get(Calendar.DAY_OF_YEAR)
        val rotating = shelves.filter { it.rtMin == 0 && !it.id.startsWith("trending") && it.id != "new-movies" }
        val picks = listOfNotNull(shelf("trending-movies"), shelf("trending-tv")) +
            listOf(rotating[day % rotating.size], rotating[(day * 7 + 3) % rotating.size]).distinct()
        return picks.mapNotNull { s ->
            try {
                row(s)
            } catch (e: Exception) {
                null
            }
        }
    }

    /** One row, or null when there's no key or fewer than four matches in your library. */
    suspend fun row(s: Shelf, limit: Int = 30): Row? = withContext(Dispatchers.IO) {
        if (!enabled) return@withContext null
        if (s.rtMin > 0 && !hasRottenTomatoes) return@withContext null
        val kind = if (s.type == "tv") "series" else "movie"
        val idx = index(kind)
        val matched = LinkedHashMap<String, MatchKey>()
        val want = if (s.rtMin > 0) 60 else limit
        for (h in hits(s)) {
            val m = match(idx, h) ?: continue
            if (!matched.containsKey(m.groupKey)) matched[m.groupKey] = m
            if (matched.size >= want) break
        }
        var ids = matched.values.map { it.id }
        val byId = app.db.items().getAll(ids).associateBy { it.id }
        val rt = HashMap<String, String>()
        if (s.rtMin > 0) {
            for (id in ids) {
                val item = byId[id] ?: continue
                val score = app.meta.rottenTomatoes(item.title, item.year, series = kind == "series") ?: continue
                if ((score.removeSuffix("%").toIntOrNull() ?: 0) >= s.rtMin) rt[id] = score
            }
            ids = ids.filter { rt.containsKey(it) }
                .sortedByDescending { rt[it]?.removeSuffix("%")?.toIntOrNull() ?: 0 }
                .take(limit)
        }
        val cards = ids.mapNotNull { byId[it] }.filter { !it.hidden }.map { item ->
            val c = app.repo.cardOf(item)
            val score = rt[item.id]
            if (score == null) c else c.copy(subtitle = listOfNotNull("RT $score", c.subtitle).joinToString(" · "))
        }
        if (cards.size < 4) null else Row("disc-${s.id}", s.title, cards)
    }

    // ---------------------------------------------------------------- TMDB lists

    private data class Hit(val tmdbId: String, val title: String, val original: String, val year: Int)

    private suspend fun hits(s: Shelf): List<Hit> {
        val cacheId = "shelf:${s.id}"
        val cached = app.db.cache().get(cacheId)
        if (cached != null && System.currentTimeMillis() - cached.savedAt < s.ttlHours * 3600_000) return parseHits(cached.json)

        val params = s.params.mapValues { resolve(it.value) }.toMutableMap()
        if (s.studio != null) {
            val company = companyId(s.studio, s.studioHint) ?: return cached?.let { parseHits(it.json) } ?: emptyList()
            params["with_companies"] = company.toString()
        }
        val out = ArrayList<Hit>()
        val arr = JSONArray()
        for (page in 1..s.pages) {
            val o = app.meta.tmdb(s.path, params + ("page" to page.toString())) ?: break
            val results = o.optJSONArray("results") ?: break
            for (i in 0 until results.length()) {
                val r = results.optJSONObject(i) ?: continue
                val title = r.str("title") ?: r.str("name") ?: continue
                val hit = Hit(
                    tmdbId = r.optLong("id").toString(),
                    title = title,
                    original = r.str("original_title") ?: r.str("original_name") ?: title,
                    year = TitleParser.yearFrom(r.str("release_date") ?: r.str("first_air_date")) ?: 0,
                )
                out += hit
                arr.put(JSONObject().put("id", hit.tmdbId).put("t", hit.title).put("o", hit.original).put("y", hit.year))
            }
            if (page >= o.optInt("total_pages", 1)) break
        }
        if (out.isEmpty()) return cached?.let { parseHits(it.json) } ?: emptyList()
        app.db.cache().put(CacheEntry(cacheId, arr.toString(), System.currentTimeMillis()))
        return out
    }

    private fun parseHits(json: String): List<Hit> = try {
        val arr = JSONArray(json)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            Hit(o.optString("id"), o.optString("t"), o.optString("o"), o.optInt("y"))
        }
    } catch (e: Exception) {
        emptyList()
    }

    /** "{-200d}" means "200 days ago" as a date, so New Releases keeps moving. */
    private fun resolve(v: String): String {
        val m = Regex("^\\{-(\\d+)d}$").find(v) ?: return v
        val cal = Calendar.getInstance()
        cal.add(Calendar.DAY_OF_YEAR, -(m.groupValues[1].toInt()))
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
    }

    /** TMDB company ids, checked by name (so a wrong guess never shows another studio's films). */
    private suspend fun companyId(name: String, hint: Int): Int? {
        val cacheId = "company:$name"
        app.db.cache().get(cacheId)?.json?.toIntOrNull()?.let { return it }
        var id: Int? = null
        if (hint > 0) {
            val o = app.meta.tmdb("company/$hint")
            if (o != null && o.optString("name").equals(name, ignoreCase = true)) id = hint
        }
        if (id == null) {
            val res = app.meta.tmdb("search/company", mapOf("query" to name))?.optJSONArray("results")
            if (res != null) {
                val exact = (0 until res.length()).mapNotNull { res.optJSONObject(it) }
                    .filter { it.optString("name").equals(name, ignoreCase = true) }
                id = (exact.firstOrNull { it.optString("origin_country") == "US" } ?: exact.firstOrNull())?.optInt("id")
            }
        }
        val found = id ?: return null
        app.db.cache().put(CacheEntry(cacheId, found.toString(), System.currentTimeMillis()))
        return found
    }

    // ---------------------------------------------------------------- matching to your library

    private class Index(val bySearch: Map<String, List<MatchKey>>, val byTmdb: Map<String, MatchKey>)

    private val indexes = HashMap<String, Pair<String, Index>>()

    private suspend fun index(kind: String): Index {
        // Rebuilt whenever the library or its filter changes.
        val stamp = "${app.sync.state.value.finishedAt}-${app.prefs.lastSync}"
        synchronized(indexes) { indexes[kind] }?.let { if (it.first == stamp) return it.second }
        val keys = app.db.items().matchKeys(kind)
        val idx = Index(
            bySearch = keys.filter { it.search.isNotBlank() }.groupBy { it.search },
            byTmdb = keys.mapNotNull { k -> k.tmdbId?.takeIf { it.isNotBlank() }?.let { it to k } }.toMap(),
        )
        synchronized(indexes) { indexes[kind] = stamp to idx }
        return idx
    }

    private fun match(idx: Index, h: Hit): MatchKey? {
        idx.byTmdb[h.tmdbId]?.let { return it }
        val a = idx.bySearch[TitleParser.normalize(h.title)].orEmpty()
        val b = if (h.original != h.title) idx.bySearch[TitleParser.normalize(h.original)].orEmpty() else emptyList()
        val cands = a + b
        if (cands.isEmpty()) return null
        if (h.year == 0) return cands.first()
        return cands.firstOrNull { it.year == h.year }
            ?: cands.firstOrNull { it.year != 0 && abs(it.year - h.year) <= 1 }
            ?: cands.firstOrNull { it.year == 0 }
    }
}
