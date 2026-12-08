package app.couch.tv.data

import app.couch.tv.CouchApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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
    /**
     * Critics and awards rows (need an OMDb key): keep only titles that pass this test.
     * "rt" Rotten Tomatoes %, "meta" Metacritic, "imdb" IMDb x10, "oscar" won an Oscar,
     * "emmy" won a Primetime Emmy, "cult" audiences loved it but critics didn't.
     */
    val score: String? = null,
    val scoreMin: Int = 0,
    /** A fixed list (award winners) instead of a TMDB list; works without any key. */
    val curated: List<Pair<String, Int>>? = null,
    /** A theme row ("Heist Movies"): TMDB's keyword id is looked up by this name. */
    val keyword: String? = null,
    val keywordHint: Int = 0,
    /** Seasonal rows only show in these months (Calendar.JANUARY = 0). */
    val months: Set<Int>? = null,
)

/**
 * Discover: trending lists, studio collections, best-of-genre and critics' picks. The lists come
 * from TMDB and change on their own (trending is weekly, "best of" follows the votes). Only titles
 * your provider actually has are shown, so everything in a row is playable.
 */
class Discover(private val app: CouchApp) {

    val enabled: Boolean get() = app.prefs.config.value.tmdbKey.isNotBlank()
    val hasOmdb: Boolean get() = app.prefs.config.value.omdbKey.isNotBlank()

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
        // Critics and awards (scores need an OMDb key; the two award lists work without any key)
        Shelf("critics", "Critics' Favorites: Rotten Tomatoes 90%+", "movie", "movie/top_rated", pages = 8, ttlHours = 24 * 7, score = "rt", scoreMin = 90),
        Shelf("critics-year", "Critics' Picks of the Past Year", "movie", "discover/movie", popular(50, "primary_release_date.gte" to "{-365d}"), pages = 6, ttlHours = 48, score = "rt", scoreMin = 90),
        Shelf("best-picture", "Oscar Best Picture Winners", "movie", "", curated = AwardLists.BEST_PICTURE),
        Shelf("oscar-winners", "Oscar Winners", "movie", "discover/movie", mapOf("sort_by" to "vote_count.desc"), pages = 8, ttlHours = 24 * 7, score = "oscar"),
        Shelf("palme", "Palme d'Or Winners (Cannes)", "movie", "", curated = AwardLists.PALME_DOR),
        Shelf("metacritic", "Metacritic Must-See: 81+", "movie", "movie/top_rated", pages = 8, ttlHours = 24 * 7, score = "meta", scoreMin = 81),
        Shelf("imdb8", "The IMDb 8+ Club", "movie", "movie/top_rated", pages = 10, ttlHours = 24 * 7, score = "imdb", scoreMin = 80),
        Shelf("emmy", "Emmy-Winning Series", "tv", "discover/tv", mapOf("sort_by" to "vote_count.desc"), pages = 6, ttlHours = 24 * 7, score = "emmy"),
        Shelf("cult-favs", "Audiences Loved It, Critics Didn't", "movie", "discover/movie", mapOf("sort_by" to "vote_count.desc"), pages = 8, ttlHours = 24 * 7, score = "cult"),
        Shelf("critics-horror", "Critics' Favorite Horror", "movie", "discover/movie", best(300, "with_genres" to "27"), pages = 5, ttlHours = 24 * 7, score = "rt", scoreMin = 90),
        Shelf("critics-comedy", "Critics' Favorite Comedies", "movie", "discover/movie", best(500, "with_genres" to "35"), pages = 5, ttlHours = 24 * 7, score = "rt", scoreMin = 92),
        Shelf("critics-thriller", "Critics' Favorite Thrillers", "movie", "discover/movie", best(500, "with_genres" to "53"), pages = 5, ttlHours = 24 * 7, score = "rt", scoreMin = 92),
        Shelf("critics-scifi", "Critics' Favorite Sci-Fi", "movie", "discover/movie", best(500, "with_genres" to "878"), pages = 5, ttlHours = 24 * 7, score = "rt", scoreMin = 90),
        Shelf("critics-animation", "Critics' Favorite Animation", "movie", "discover/movie", best(300, "with_genres" to "16"), pages = 5, ttlHours = 24 * 7, score = "rt", scoreMin = 95),
        Shelf("critics-docs", "Acclaimed Documentaries: RT 95%+", "movie", "discover/movie", best(100, "with_genres" to "99"), pages = 5, ttlHours = 24 * 7, score = "rt", scoreMin = 95),
        Shelf("most-voted", "Everyone's Seen These: Most-Rated Movies", "movie", "discover/movie", mapOf("sort_by" to "vote_count.desc"), pages = 4, ttlHours = 24 * 7),
        Shelf("box-office", "Biggest Box Office Hits", "movie", "discover/movie", mapOf("sort_by" to "revenue.desc"), pages = 4, ttlHours = 24 * 7),
        Shelf("most-voted-tv", "Most-Watched Series of All Time", "tv", "discover/tv", mapOf("sort_by" to "vote_count.desc"), pages = 4, ttlHours = 24 * 7),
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
        Shelf("cult-film", "Cult Classics", "movie", "discover/movie", best(300), keyword = "cult film"),
        Shelf("twist", "Twist Endings", "movie", "discover/movie", best(1000), keyword = "twist ending"),
        Shelf("spy", "Spy Movies", "movie", "discover/movie", best(500), keyword = "spy"),
        Shelf("revenge", "Revenge Thrillers", "movie", "discover/movie", best(800), keyword = "revenge"),
        Shelf("survival", "Survival Stories", "movie", "discover/movie", best(800), keyword = "survival"),
        Shelf("road-trip", "Road Movies", "movie", "discover/movie", best(300), keyword = "road trip"),
        Shelf("short", "Quick Watches: Under 90 Minutes", "movie", "discover/movie", best(1000, "with_runtime.lte" to "90")),
        Shelf("epic", "Epics: 2½ Hours or More", "movie", "discover/movie", best(2000, "with_runtime.gte" to "150")),

        // Decades
        Shelf("2020s", "Best of the 2020s", "movie", "discover/movie", decade(2020, 1500)),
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

    private fun libraryStamp() = "${app.sync.state.value.finishedAt}-${app.prefs.lastSync}"

    /** A few rows for the home screen: trending always, plus two "best of" rows that change daily. */
    suspend fun homeRows(): List<Row> {
        if (!enabled) return emptyList()
        val day = Calendar.getInstance().get(Calendar.DAY_OF_YEAR)
        val active = activeShelves()
        val now = setOf("trending-movies", "trending-tv", "trending-today", "popular-movies", "popular-tv", "new-movies", "new-tv", "on-air")
        val rotating = active.filter { it.score == null && it.months == null && it.id !in now }
        val seasonal = active.filter { it.months != null }
        val picks = listOfNotNull(shelf("trending-movies"), shelf("trending-tv")) + seasonal +
            listOf(rotating[day % rotating.size], rotating[(day * 7 + 3) % rotating.size]).distinct()
        val rows = picks.mapNotNull { s ->
            try {
                row(s)
            } catch (e: Exception) {
                null
            }
        }
        // Personal rows first: what's coming for your shows, then picks based on what you watched.
        val soon = try {
            app.shows.comingSoon()
        } catch (e: Exception) {
            null
        }
        val personal = try {
            becauseYouWatched()
        } catch (e: Exception) {
            emptyList()
        }
        val all = listOfNotNull(soon) + rows.take(2) + personal + rows.drop(2)
        // The snapshot skips "Coming soon": its dates must always be current.
        saveSnapshot(all.filter { it.key != "soon" })
        return all
    }

    /** Up to two rows of TMDB recommendations for titles you watched lately, only what's in your library. */
    private suspend fun becauseYouWatched(): List<Row> {
        val cutoff = System.currentTimeMillis() - 30L * 24 * 3600_000
        val recent = app.db.progress().recent()
            .filter { it.updatedAt > cutoff && (it.finished || it.positionMs > 15 * 60_000) && (it.kind == "movie" || it.kind == "episode") }
            .map { it.itemId }
            .distinct()
        val sources = app.repo.itemsInOrder(recent).distinctBy { it.groupKey }.take(4)
        val out = ArrayList<Row>()
        val watched = app.repo.watched.value
        for (src in sources) {
            if (out.size >= 2) break
            val type = if (src.kind == "series") "tv" else "movie"
            val id = withContext(Dispatchers.IO) {
                src.tmdbId?.trim()?.takeIf { it.isNotEmpty() && it.all(Char::isDigit) } ?: app.meta.findTmdbId(type, src.title, src.year)
            } ?: continue
            val shelf = Shelf("byw-$type-$id", "Because you watched ${src.title}", type, "$type/$id/recommendations", pages = 2, ttlHours = 24 * 7)
            val r = row(shelf) ?: continue
            val cards = r.cards.filter { c -> c.item?.let { it.groupKey !in watched && it.groupKey != src.groupKey } != false }
            if (cards.size >= 4) out += r.copy(cards = cards)
        }
        return out
    }

    /**
     * "With Tom Hanks · 23 in your library" and "Directed by Christopher Nolan": the films and
     * series of the people a search matches, from TMDB, matched to your library the same way the
     * Discover rows are. Throws when TMDB can't be reached, so the screen can say so.
     */
    suspend fun people(query: String): List<Row> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (!enabled || q.length < 3) return@withContext emptyList()
        val res = app.meta.tmdb("search/person", mapOf("query" to q))
            ?: throw java.io.IOException("TMDB didn't answer the people search")
        val arr = res.optJSONArray("results") ?: return@withContext emptyList()
        val found = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
            .filter { it.optDouble("popularity", 0.0) >= 1.0 }
            .take(2)
        found.mapNotNull { p -> personRow(p.optLong("id").toString(), p.optString("name"), p.optString("known_for_department")) }
    }

    private suspend fun personRow(id: String, name: String, dept: String): Row? {
        val cacheId = "person:$id"
        val cached = app.db.cache().get(cacheId)
        val credits = if (cached != null && System.currentTimeMillis() - cached.savedAt < 7L * 24 * 3600_000) {
            JSONObject(cached.json)
        } else {
            (app.meta.tmdb("person/$id/combined_credits") ?: return null).also {
                app.db.cache().put(CacheEntry(cacheId, it.toString(), System.currentTimeMillis()))
            }
        }
        val directing = dept == "Directing"
        val list = if (directing) credits.optJSONArray("crew") else credits.optJSONArray("cast")
        val entries = (0 until (list?.length() ?: 0)).mapNotNull { list?.optJSONObject(it) }
            .filter { !directing || it.optString("job") == "Director" }
            .sortedByDescending { it.optInt("vote_count") }
        val movies = index("movie")
        val series = index("series")
        val seen = HashSet<String>()
        val ids = ArrayList<String>()
        for (e in entries) {
            val tv = e.optString("media_type") == "tv"
            val title = e.str("title") ?: e.str("name") ?: continue
            val hit = Hit(
                tmdbId = e.optLong("id").toString(),
                title = title,
                original = e.str("original_title") ?: e.str("original_name") ?: title,
                year = TitleParser.yearFrom(e.str("release_date") ?: e.str("first_air_date")) ?: 0,
                poster = e.str("poster_path"),
                backdrop = e.str("backdrop_path"),
            )
            val m = match(if (tv) series else movies, hit) ?: continue
            if (seen.add(m.groupKey)) ids += m.id
            if (ids.size >= 40) break
        }
        if (ids.isEmpty()) return null
        val cards = app.repo.itemsInOrder(ids).filter { !it.hidden }.map { app.repo.cardOf(it) }
        if (cards.isEmpty()) return null
        val title = (if (directing) "Directed by $name" else "With $name") + " · ${cards.size} in your library"
        return Row("person-$id", title, cards)
    }

    /** The other films of a collection (e.g. The Godfather Collection) in release order, as far as they're in your library. */
    suspend fun collection(collectionId: String, name: String): Row? = withContext(Dispatchers.IO) {
        if (!enabled) return@withContext null
        val cacheId = "collection:$collectionId"
        val cached = app.db.cache().get(cacheId)
        val o = if (cached != null && System.currentTimeMillis() - cached.savedAt < 7L * 24 * 3600_000) {
            JSONObject(cached.json)
        } else {
            (app.meta.tmdb("collection/$collectionId") ?: return@withContext null).also {
                app.db.cache().put(CacheEntry(cacheId, it.toString(), System.currentTimeMillis()))
            }
        }
        val parts = o.optJSONArray("parts") ?: return@withContext null
        val idx = index("movie")
        val ordered = (0 until parts.length()).mapNotNull { parts.optJSONObject(it) }
            .sortedBy { it.optString("release_date").ifBlank { "9999" } }
        val ids = ArrayList<String>()
        val seen = HashSet<String>()
        for (p in ordered) {
            val title = p.str("title") ?: continue
            val hit = Hit(p.optLong("id").toString(), title, p.str("original_title") ?: title, TitleParser.yearFrom(p.str("release_date")) ?: 0, p.str("poster_path"), p.str("backdrop_path"))
            val m = match(idx, hit) ?: continue
            if (seen.add(m.groupKey)) ids += m.id
        }
        val cards = app.repo.itemsInOrder(ids).filter { !it.hidden }.map { app.repo.cardOf(it) }
        if (cards.size < 2) null else Row("collection-$collectionId", name, cards)
    }

    /**
     * The Home rows from last time, rebuilt from the library in a moment, so Home appears at once
     * when Couch starts while the fresh rows load in the background.
     */
    suspend fun homeSnapshot(): List<Row> = withContext(Dispatchers.IO) {
        val c = app.db.cache().get("home-discover") ?: return@withContext emptyList()
        try {
            val arr = JSONArray(c.json)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val idArr = o.optJSONArray("ids") ?: return@mapNotNull null
                val ids = (0 until idArr.length()).map { idArr.optString(it) }
                val cards = app.repo.itemsInOrder(ids).filter { !it.hidden }.map { app.repo.cardOf(it) }
                if (cards.size < 4) null else Row(o.optString("key"), o.optString("title"), cards)
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private suspend fun saveSnapshot(rows: List<Row>) {
        if (rows.isEmpty()) return
        val arr = JSONArray()
        rows.forEach { r ->
            arr.put(JSONObject().put("key", r.key).put("title", r.title).put("ids", JSONArray(r.cards.map { it.id })))
        }
        try {
            app.db.cache().put(CacheEntry("home-discover", arr.toString(), System.currentTimeMillis()))
        } catch (e: Exception) {
            // Only a shortcut for next time.
        }
    }

    /** One row, or null when a needed key is missing or fewer than four titles are in your library. */
    suspend fun row(s: Shelf, limit: Int = 30): Row? = withContext(Dispatchers.IO) {
        if (s.curated == null && !enabled) return@withContext null
        if (s.score != null && !hasOmdb) return@withContext null
        val kind = if (s.type == "tv") "series" else "movie"
        val idx = index(kind)
        val matched = LinkedHashMap<String, MatchKey>()
        val want = if (s.score != null) 80 else limit
        val source = s.curated?.map { (t, y) -> Hit("", t, t, y) } ?: hits(s)
        val hitFor = HashMap<String, Hit>()
        for (h in source) {
            val m = match(idx, h) ?: continue
            if (!matched.containsKey(m.groupKey)) {
                matched[m.groupKey] = m
                hitFor[m.id] = h
            }
            if (matched.size >= want) break
        }
        var ids = matched.values.map { it.id }
        val byId = app.db.items().getAll(ids).associateBy { it.id }
        // These titles now have TMDB's own poster and backdrop for free: sharper covers everywhere.
        for ((id, h) in hitFor) byId[id]?.let { app.art.learn(it, h.poster, h.backdrop) }
        val labels = HashMap<String, String>()
        if (s.score != null) {
            val ranked = HashMap<String, Double>()
            // A few lookups at a time; answers are cached for a month.
            for (chunk in ids.chunked(6)) {
                val results = coroutineScope {
                    chunk.map { id ->
                        async {
                            val item = byId[id] ?: return@async null
                            val sc = app.meta.scores(item.title, item.year, series = kind == "series") ?: return@async null
                            judge(s, sc)?.let { id to it }
                        }
                    }.awaitAll()
                }
                results.filterNotNull().forEach { (id, v) ->
                    ranked[id] = v.first
                    labels[id] = v.second
                }
            }
            ids = ids.filter { ranked.containsKey(it) }.sortedByDescending { ranked[it] }.take(limit)
        } else {
            ids = ids.take(limit)
        }
        val cards = ids.mapNotNull { byId[it] }.filter { !it.hidden }.map { item ->
            val c = app.repo.cardOf(item)
            val label = labels[item.id]
            if (label == null) c else c.copy(subtitle = listOfNotNull(label, c.subtitle).joinToString(" · "))
        }
        if (cards.size < 4) null else Row("disc-${s.id}", s.title, cards)
    }

    /** Whether a title passes a critics/awards row, with its sort value and a short label. */
    private fun judge(s: Shelf, sc: MetaService.Scores): Pair<Double, String>? {
        val min = s.scoreMin
        return when (s.score) {
            "rt" -> sc.rt?.takeIf { it >= min }?.let { it.toDouble() to "RT $it%" }
            "meta" -> sc.meta?.takeIf { it >= min }?.let { it.toDouble() to "Metacritic $it" }
            "imdb" -> sc.imdb?.takeIf { it * 10 >= min && sc.votes >= 25_000 }?.let { it to "IMDb $it" }
            "oscar" -> Regex("""Won (\d+) Oscars?""").find(sc.awards.orEmpty())?.groupValues?.get(1)?.toIntOrNull()
                ?.let { n -> n.toDouble() to (if (n == 1) "Won 1 Oscar" else "Won $n Oscars") }
            "emmy" -> Regex("""Won (\d+) Primetime Emmys?""").find(sc.awards.orEmpty())?.groupValues?.get(1)?.toIntOrNull()
                ?.let { n -> n.toDouble() to (if (n == 1) "Won 1 Emmy" else "Won $n Emmys") }
            "cult" -> {
                val imdb = sc.imdb ?: return null
                val rt = sc.rt ?: return null
                if (imdb >= 7.3 && rt <= 60 && sc.votes >= 20_000) imdb to "IMDb $imdb · RT $rt%" else null
            }
            else -> null
        }
    }

    // ---------------------------------------------------------------- TMDB lists

    private data class Hit(
        val tmdbId: String,
        val title: String,
        val original: String,
        val year: Int,
        val poster: String? = null,
        val backdrop: String? = null,
    )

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
                    poster = r.str("poster_path"),
                    backdrop = r.str("backdrop_path"),
                )
                out += hit
                arr.put(
                    JSONObject().put("id", hit.tmdbId).put("t", hit.title).put("o", hit.original).put("y", hit.year)
                        .put("p", hit.poster ?: JSONObject.NULL).put("b", hit.backdrop ?: JSONObject.NULL),
                )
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
            Hit(o.optString("id"), o.optString("t"), o.optString("o"), o.optInt("y"), o.str("p"), o.str("b"))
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
