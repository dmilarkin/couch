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
    /** A theme row ("Heist Movies"): TMDB's keyword id is looked up by this name. */
    val keyword: String? = null,
    val keywordHint: Int = 0,
    /** Seasonal rows only show in these months (Calendar.JANUARY = 0). */
    val months: Set<Int>? = null,
)

/** A genre page (Horror, Comedy...). */
data class BrowseSource(
    val id: String,
    val title: String,
    val movieGenre: Int = 0,
    val tvGenre: Int = 0,
    /** Matching genre in Couch's own tags (from category names and provider data). */
    val localGenre: String? = null,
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

    private fun popular(minVotes: Int, vararg extra: Pair<String, String>): Map<String, String> =
        mapOf("sort_by" to "popularity.desc", "vote_count.gte" to minVotes.toString()) + extra

    private fun decade(from: Int, minVotes: Int): Map<String, String> =
        best(minVotes, "primary_release_date.gte" to "$from-01-01", "primary_release_date.lte" to "${from + 9}-12-31")

    val shelves: List<Shelf> = listOf(
        // What's on now
        Shelf("trending-movies", "Trending Movies This Week", "movie", "trending/movie/week", pages = 4, ttlHours = 12),
        Shelf("trending-tv", "Trending Series This Week", "tv", "trending/tv/week", pages = 4, ttlHours = 12),
        Shelf(
            "christmas", "Christmas Movies", "movie", "discover/movie", popular(100), pages = 6,
            keyword = "christmas", keywordHint = 207317, months = setOf(Calendar.NOVEMBER, Calendar.DECEMBER),
        ),
        Shelf("trending-today", "Trending Today", "movie", "trending/movie/day", pages = 3, ttlHours = 6),
        Shelf("popular-movies", "Popular Movies Right Now", "movie", "movie/popular", pages = 5, ttlHours = 24),
        Shelf("popular-tv", "Popular Series Right Now", "tv", "tv/popular", pages = 5, ttlHours = 24),
        Shelf("new-movies", "New Releases", "movie", "discover/movie", popular(80, "primary_release_date.gte" to "{-200d}"), ttlHours = 24),
        Shelf("new-tv", "New Series This Year", "tv", "discover/tv", popular(40, "first_air_date.gte" to "{-365d}"), ttlHours = 24),
        Shelf("on-air", "New Episodes This Week", "tv", "tv/on_the_air", pages = 4, ttlHours = 24),
        Shelf("best-year", "Best of the Past Year", "movie", "discover/movie", best(300, "primary_release_date.gte" to "{-365d}"), ttlHours = 48),
        Shelf("critics", "Critics' Favorites: Rotten Tomatoes 90%+", "movie", "movie/top_rated", pages = 8, ttlHours = 24 * 7, rtMin = 90),
        Shelf("top-movies", "Top Rated Movies of All Time", "movie", "movie/top_rated", pages = 8, ttlHours = 24 * 7),
        Shelf("top-tv", "Top Rated Series of All Time", "tv", "tv/top_rated", pages = 5),
        Shelf("gems", "Hidden Gems", "movie", "discover/movie", best(150, "vote_count.lte" to "1500", "vote_average.gte" to "7.2"), pages = 5),

        // Studios
        Shelf("a24", "Best of A24", "movie", "discover/movie", best(150), studio = "A24", studioHint = 41077),
        Shelf("neon", "Best of Neon", "movie", "discover/movie", best(100), studio = "NEON", studioHint = 90733),
        Shelf("ghibli", "Studio Ghibli", "movie", "discover/movie", best(100), studio = "Studio Ghibli", studioHint = 10342),
        Shelf("pixar", "Pixar", "movie", "discover/movie", best(300), studio = "Pixar", studioHint = 3),
        Shelf("marvel", "Marvel Studios", "movie", "discover/movie", popular(300), studio = "Marvel Studios", studioHint = 420),
        Shelf("dreamworks", "DreamWorks Animation", "movie", "discover/movie", best(300), studio = "DreamWorks Animation", studioHint = 521),
        Shelf("blumhouse", "Blumhouse Horror", "movie", "discover/movie", best(300), studio = "Blumhouse Productions", studioHint = 3172),
        Shelf("focus", "Best of Focus Features", "movie", "discover/movie", best(300), studio = "Focus Features", studioHint = 10146),
        Shelf("searchlight", "Best of Searchlight", "movie", "discover/movie", best(300), studio = "Searchlight Pictures", studioHint = 127929),

        // Best of each genre
        Shelf("docs", "Best Documentaries", "movie", "discover/movie", best(300, "with_genres" to "99")),
        Shelf("horror", "Best Horror", "movie", "discover/movie", best(1500, "with_genres" to "27")),
        Shelf("scifi", "Best Sci-Fi", "movie", "discover/movie", best(2500, "with_genres" to "878")),
        Shelf("thriller", "Best Thrillers", "movie", "discover/movie", best(2500, "with_genres" to "53")),
        Shelf("action", "Best Action", "movie", "discover/movie", best(4000, "with_genres" to "28")),
        Shelf("comedy", "Best Comedies", "movie", "discover/movie", best(2500, "with_genres" to "35")),
        Shelf("crime", "Best Crime", "movie", "discover/movie", best(2500, "with_genres" to "80")),
        Shelf("mystery", "Best Mysteries", "movie", "discover/movie", best(1500, "with_genres" to "9648")),
        Shelf("drama", "Best Dramas", "movie", "discover/movie", best(5000, "with_genres" to "18")),
        Shelf("adventure", "Best Adventure", "movie", "discover/movie", best(4000, "with_genres" to "12")),
        Shelf("fantasy", "Best Fantasy", "movie", "discover/movie", best(2500, "with_genres" to "14")),
        Shelf("animation", "Best Animation", "movie", "discover/movie", best(1500, "with_genres" to "16")),
        Shelf("family", "Best Family Movies", "movie", "discover/movie", best(1500, "with_genres" to "10751")),
        Shelf("romance", "Best Romance", "movie", "discover/movie", best(1500, "with_genres" to "10749")),
        Shelf("war", "Best War Movies", "movie", "discover/movie", best(800, "with_genres" to "10752")),
        Shelf("history", "Best Historical Movies", "movie", "discover/movie", best(800, "with_genres" to "36")),
        Shelf("western", "Best Westerns", "movie", "discover/movie", best(300, "with_genres" to "37")),
        Shelf("music", "Best Music Movies", "movie", "discover/movie", best(500, "with_genres" to "10402")),

        // Themes (TMDB keywords, looked up by name)
        Shelf("true-story", "Based on a True Story", "movie", "discover/movie", best(1000), keyword = "based on true story", keywordHint = 9672),
        Shelf("heist", "Heist Movies", "movie", "discover/movie", best(500), keyword = "heist", keywordHint = 10051),
        Shelf("time-travel", "Time Travel", "movie", "discover/movie", best(500), keyword = "time travel", keywordHint = 4379),
        Shelf("superhero", "Superheroes", "movie", "discover/movie", popular(1000), keyword = "superhero", keywordHint = 9715),
        Shelf("serial-killer", "Serial Killer Thrillers", "movie", "discover/movie", best(500), keyword = "serial killer", keywordHint = 10714),
        Shelf("dystopia", "Dystopian Futures", "movie", "discover/movie", best(500), keyword = "dystopia", keywordHint = 4565),
        Shelf("zombie", "Zombies", "movie", "discover/movie", best(300), keyword = "zombie", keywordHint = 12377),
        Shelf("coming-of-age", "Coming of Age", "movie", "discover/movie", best(500), keyword = "coming of age", keywordHint = 10683),
        Shelf("sports", "Sports Movies", "movie", "discover/movie", best(300), keyword = "sports", keywordHint = 6075),

        // Decades
        Shelf("2010s", "Best of the 2010s", "movie", "discover/movie", decade(2010, 3000)),
        Shelf("2000s", "Best of the 2000s", "movie", "discover/movie", decade(2000, 3000)),
        Shelf("1990s", "Best of the 90s", "movie", "discover/movie", decade(1990, 2000)),
        Shelf("1980s", "Best of the 80s", "movie", "discover/movie", decade(1980, 1500)),
        Shelf("1970s", "Best of the 70s", "movie", "discover/movie", decade(1970, 800)),
        Shelf("classics", "Timeless Classics", "movie", "discover/movie", best(800, "primary_release_date.lte" to "1969-12-31")),

        // World cinema
        Shelf("british", "Best British Movies", "movie", "discover/movie", best(1000, "with_origin_country" to "GB")),
        Shelf("french", "Best French Cinema", "movie", "discover/movie", best(300, "with_original_language" to "fr")),
        Shelf("korean", "Best Korean Movies", "movie", "discover/movie", best(300, "with_original_language" to "ko")),
        Shelf("japanese", "Best Japanese Movies", "movie", "discover/movie", best(300, "with_original_language" to "ja")),
        Shelf("spanish", "Best Spanish-Language Movies", "movie", "discover/movie", best(300, "with_original_language" to "es")),
        Shelf("italian", "Best Italian Movies", "movie", "discover/movie", best(300, "with_original_language" to "it")),
        Shelf("indian", "Best Indian Movies", "movie", "discover/movie", best(150, "with_original_language" to "hi")),

        // Series
        Shelf("miniseries", "Best Miniseries", "tv", "discover/tv", best(200, "with_type" to "2")),
        Shelf("drama-tv", "Best Drama Series", "tv", "discover/tv", best(1000, "with_genres" to "18")),
        Shelf("crime-tv", "Gripping Crime Series", "tv", "discover/tv", best(500, "with_genres" to "80")),
        Shelf("comedy-tv", "Best Comedy Series", "tv", "discover/tv", best(500, "with_genres" to "35")),
        Shelf("scifi-tv", "Best Sci-Fi & Fantasy Series", "tv", "discover/tv", best(500, "with_genres" to "10765")),
        Shelf("mystery-tv", "Best Mystery Series", "tv", "discover/tv", best(300, "with_genres" to "9648")),
        Shelf("action-tv", "Best Action & Adventure Series", "tv", "discover/tv", best(500, "with_genres" to "10759")),
        Shelf("docuseries", "Best Docuseries", "tv", "discover/tv", best(150, "with_genres" to "99")),
        Shelf("animated-tv", "Best Animated Series", "tv", "discover/tv", best(500, "with_genres" to "16")),
        Shelf("anime-tv", "Best Anime", "tv", "discover/tv", best(200, "with_genres" to "16", "with_original_language" to "ja")),
        Shelf("kdrama", "Best K-Dramas", "tv", "discover/tv", best(100, "with_genres" to "18", "with_original_language" to "ko")),
        Shelf("british-tv", "Best British Series", "tv", "discover/tv", best(300, "with_origin_country" to "GB")),
        Shelf("reality-tv", "Popular Reality TV", "tv", "discover/tv", popular(20, "with_genres" to "10764")),
        Shelf("kids-tv", "Popular Kids' Series", "tv", "discover/tv", popular(30, "with_genres" to "10762")),
    )

    /** The rows that apply today (seasonal ones only in season). */
    fun activeShelves(): List<Shelf> {
        val month = Calendar.getInstance().get(Calendar.MONTH)
        return shelves.filter { it.months == null || month in it.months }
    }

    fun shelf(id: String): Shelf? = shelves.firstOrNull { it.id == id }

    // ---------------------------------------------------------------- genre pages

    val genres: List<BrowseSource> = listOf(
        BrowseSource("g-action", "Action", movieGenre = 28, tvGenre = 10759, localGenre = "Action"),
        BrowseSource("g-comedy", "Comedy", movieGenre = 35, tvGenre = 35, localGenre = "Comedy"),
        BrowseSource("g-horror", "Horror", movieGenre = 27, localGenre = "Horror"),
        BrowseSource("g-thriller", "Thriller", movieGenre = 53, localGenre = "Thriller"),
        BrowseSource("g-scifi", "Sci-Fi", movieGenre = 878, tvGenre = 10765, localGenre = "Sci-Fi"),
        BrowseSource("g-drama", "Drama", movieGenre = 18, tvGenre = 18, localGenre = "Drama"),
        BrowseSource("g-crime", "Crime", movieGenre = 80, tvGenre = 80, localGenre = "Crime"),
        BrowseSource("g-romance", "Romance", movieGenre = 10749, localGenre = "Romance"),
        BrowseSource("g-animation", "Animation", movieGenre = 16, tvGenre = 16, localGenre = "Animation"),
        BrowseSource("g-family", "Family", movieGenre = 10751, tvGenre = 10751, localGenre = "Family"),
        BrowseSource("g-docs", "Documentary", movieGenre = 99, tvGenre = 99, localGenre = "Documentary"),
        BrowseSource("g-fantasy", "Fantasy", movieGenre = 14, tvGenre = 10765, localGenre = "Fantasy"),
        BrowseSource("g-mystery", "Mystery", movieGenre = 9648, tvGenre = 9648, localGenre = "Mystery"),
        BrowseSource("g-adventure", "Adventure", movieGenre = 12, tvGenre = 10759, localGenre = "Adventure"),
        BrowseSource("g-war", "War", movieGenre = 10752, tvGenre = 10768, localGenre = "War"),
        BrowseSource("g-western", "Western", movieGenre = 37, tvGenre = 37, localGenre = "Western"),
        BrowseSource("g-history", "History", movieGenre = 36, localGenre = "History"),
        BrowseSource("g-music", "Music", movieGenre = 10402, localGenre = "Music"),
    )

    fun source(id: String): BrowseSource? = genres.firstOrNull { it.id == id }

    private val collections = HashMap<String, Pair<String, List<String>>>()

    /**
     * Everything in your library for a genre, best first. kind is "movie" or "series", sort is
     * "popular" or "top". With a TMDB key, TMDB's list for the genre comes first (matched to your
     * library), then titles your provider files under that genre.
     */
    suspend fun collection(src: BrowseSource, kind: String, sort: String): List<String> = withContext(Dispatchers.IO) {
        val key = "${src.id}|$kind|$sort"
        // The TMDB key is part of the stamp, so adding one refreshes the page.
        val stamp = libraryStamp() + "|" + enabled
        synchronized(collections) { collections[key] }?.let { if (it.first == stamp) return@withContext it.second }
        val ids = ArrayList<String>()
        val groups = HashSet<String>()
        if (enabled) {
            val shelf = collectionShelf(src, kind, sort)
            if (shelf != null) {
                val idx = index(kind)
                for (h in hits(shelf)) {
                    val m = match(idx, h) ?: continue
                    if (groups.add(m.groupKey)) ids += m.id
                }
            }
        }
        if (src.localGenre != null) {
            val order = if (sort == "top") Sort.Rating else Sort.Recent
            app.repo.browse(Filter(kind, genre = src.localGenre, sort = order), 0, 400).forEach {
                if (groups.add(it.groupKey)) ids += it.id
            }
        }
        // Don't remember an empty page while the library is still loading.
        if (ids.isNotEmpty() || !app.sync.state.value.running) synchronized(collections) { collections[key] = stamp to ids }
        ids
    }

    private fun collectionShelf(src: BrowseSource, kind: String, sort: String): Shelf? {
        val tv = kind == "series"
        val g = if (tv) src.tvGenre else src.movieGenre
        if (g == 0) return null
        val params = HashMap<String, String>()
        if (sort == "top") {
            params["sort_by"] = "vote_average.desc"
            params["vote_count.gte"] = if (tv) "150" else "300"
        } else {
            params["sort_by"] = "popularity.desc"
            params["vote_count.gte"] = if (tv) "20" else "50"
        }
        params["with_genres"] = g.toString()
        return Shelf(
            id = "col-${src.id}-$kind-$sort",
            title = src.title,
            type = if (tv) "tv" else "movie",
            path = if (tv) "discover/tv" else "discover/movie",
            params = params,
            pages = 15,
            ttlHours = 48,
        )
    }

    private fun libraryStamp() = "${app.sync.state.value.finishedAt}-${app.prefs.lastSync}"

    /** A few rows for the home screen: trending always, plus two "best of" rows that change daily. */
    suspend fun homeRows(): List<Row> {
        if (!enabled) return emptyList()
        val day = Calendar.getInstance().get(Calendar.DAY_OF_YEAR)
        val active = activeShelves()
        val now = setOf("trending-movies", "trending-tv", "trending-today", "popular-movies", "popular-tv", "new-movies", "new-tv", "on-air")
        val rotating = active.filter { it.rtMin == 0 && it.months == null && it.id !in now }
        val seasonal = active.filter { it.months != null }
        val picks = listOfNotNull(shelf("trending-movies"), shelf("trending-tv")) + seasonal +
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
        if (s.keyword != null) {
            val kw = keywordId(s.keyword, s.keywordHint) ?: return cached?.let { parseHits(it.json) } ?: emptyList()
            params["with_keywords"] = kw.toString()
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

    /** TMDB keyword ids, checked by name like the studios. */
    private suspend fun keywordId(name: String, hint: Int): Int? {
        val cacheId = "keyword:$name"
        app.db.cache().get(cacheId)?.json?.toIntOrNull()?.let { return it }
        var id: Int? = null
        if (hint > 0) {
            val o = app.meta.tmdb("keyword/$hint")
            if (o != null && o.optString("name").equals(name, ignoreCase = true)) id = hint
        }
        if (id == null) {
            val res = app.meta.tmdb("search/keyword", mapOf("query" to name))?.optJSONArray("results")
            if (res != null) {
                id = (0 until res.length()).mapNotNull { res.optJSONObject(it) }
                    .firstOrNull { it.optString("name").equals(name, ignoreCase = true) }?.optInt("id")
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
        val stamp = libraryStamp()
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
