package app.couch.tv.data

import app.couch.tv.CouchApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Sharper artwork from TMDB: poster, backdrop and the stylized title logo for each movie and series.
 *
 * Provider artwork is often small or watermarked. When a title matches TMDB, its pictures are used
 * instead, and the provider's stay as the fallback. Each title is looked up once (shared by all its
 * versions) and kept for a month. Lookups happen as titles come on screen, three at a time, so
 * scrolling past a row costs nothing.
 */
class ArtService(private val app: CouchApp) {

    data class Art(val poster: String?, val backdrop: String?, val logo: String?, val full: Boolean)

    companion object {
        private const val IMG = "https://image.tmdb.org/t/p/"
        private val NONE = Art(null, null, null, true)
        private val TMDB_SIZE = Regex("""(image\.tmdb\.org/t/p/)w(\d+)/""")
        private const val RETRY_MISSING_MS = 7L * 24 * 3600_000

        /** True when a picture is already hosted by TMDB (then it only needs the right size). */
        fun isTmdb(url: String?): Boolean = url?.contains("image.tmdb.org/t/p/") == true

        /**
         * Many providers link TMDB's own pictures in a small size (w185 and so on). Asking TMDB for a
         * larger copy of the same picture costs nothing. Larger sizes are left alone.
         */
        fun sharpen(url: String?, width: Int = 342): String? {
            if (url == null) return null
            val m = TMDB_SIZE.find(url) ?: return url
            val w = m.groupValues[2].toIntOrNull() ?: return url
            return if (w >= width) url else url.replaceRange(m.range, "${m.groupValues[1]}w$width/")
        }
    }

    private val mem = object : LinkedHashMap<String, Art>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Art>?): Boolean = size > 3000
    }
    private val gate = Semaphore(3)

    private fun key(item: Item) = "art:${item.kind}|${item.groupKey}"

    /** What's already known, without any lookup. */
    fun peek(item: Item): Art? = synchronized(mem) { mem[key(item)] }?.takeIf { it != NONE }

    /**
     * Artwork for a title, looked up when needed. With needLogo, a title known only from a Discover
     * list (poster and backdrop, no logo yet) is looked up in full.
     */
    suspend fun get(item: Item, needLogo: Boolean = false): Art? {
        if (item.kind != "movie" && item.kind != "series") return null
        val k = key(item)
        synchronized(mem) { mem[k] }?.let { a -> if (a == NONE || !needLogo || a.full) return a.takeIf { it != NONE } }
        return withContext(Dispatchers.IO) {
            val c = app.db.cache().get(k)
            val stored = c?.let { parse(it.json) }
            if (stored != null) {
                val recentMiss = stored == NONE && System.currentTimeMillis() - c.savedAt < RETRY_MISSING_MS
                if (recentMiss || (stored != NONE && (!needLogo || stored.full))) {
                    remember(k, stored)
                    return@withContext stored.takeIf { it != NONE }
                }
            }
            if (!app.discover.enabled) return@withContext stored?.takeIf { it != NONE }
            // null = TMDB couldn't be reached; keep what we had and try again another time.
            val fetched = gate.withPermit { fetch(item) } ?: return@withContext stored?.takeIf { it != NONE }
            remember(k, fetched)
            app.db.cache().put(CacheEntry(k, toJson(fetched), System.currentTimeMillis()))
            fetched.takeIf { it != NONE }
        }
    }

    /** Discover lists already carry TMDB's poster and backdrop for the titles they match: keep them. */
    fun learn(item: Item, posterPath: String?, backdropPath: String?) {
        if (posterPath == null && backdropPath == null) return
        val k = key(item)
        val art = Art(posterPath?.let { IMG + "w342" + it }, backdropPath?.let { IMG + "w1280" + it }, null, false)
        synchronized(mem) {
            if (mem.containsKey(k)) return
            mem[k] = art
        }
        app.scope.launch(Dispatchers.IO) {
            try {
                if (app.db.cache().get(k) == null) app.db.cache().put(CacheEntry(k, toJson(art), System.currentTimeMillis()))
            } catch (e: Exception) {
                // Only a cache; ignore.
            }
        }
    }

    private fun remember(k: String, a: Art) {
        synchronized(mem) { mem[k] = a }
    }

    /** Returns NONE when TMDB doesn't know the title, null when TMDB couldn't be reached. */
    private fun fetch(item: Item): Art? {
        val type = if (item.kind == "series") "tv" else "movie"
        val id = item.tmdbId?.trim()?.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }
            ?: app.meta.findTmdbId(type, item.title, item.year)
            ?: return NONE
        val langs = listOfNotNull(TitleParser.ISO[app.prefs.config.value.prefLang], "en", "null").distinct()
        val d = app.meta.tmdb("$type/$id", mapOf("append_to_response" to "images", "include_image_language" to langs.joinToString(",")))
            ?: return null
        return Art(
            poster = d.str("poster_path")?.let { IMG + "w342" + it },
            backdrop = d.str("backdrop_path")?.let { IMG + "w1280" + it },
            logo = pickLogo(d.optJSONObject("images")?.optJSONArray("logos"), langs),
            full = true,
        )
    }

    /** The best title logo: in your language, then English, then textless; PNGs only (TV can't draw SVG). */
    private fun pickLogo(logos: JSONArray?, langs: List<String>): String? {
        if (logos == null) return null
        val all = (0 until logos.length()).mapNotNull { logos.optJSONObject(it) }
            .filter { it.optString("file_path").endsWith(".png") }
        if (all.isEmpty()) return null
        fun rank(o: JSONObject): Int {
            val lang = if (o.isNull("iso_639_1")) "null" else o.optString("iso_639_1")
            val i = langs.indexOf(lang)
            return if (i < 0) langs.size else i
        }
        val best = all.sortedWith(compareBy<JSONObject> { rank(it) }.thenByDescending { it.optDouble("vote_average", 0.0) }).first()
        return IMG + "w500" + best.optString("file_path")
    }

    private fun toJson(a: Art): String =
        if (a == NONE) {
            "{}"
        } else {
            JSONObject()
                .put("p", a.poster ?: JSONObject.NULL)
                .put("b", a.backdrop ?: JSONObject.NULL)
                .put("l", a.logo ?: JSONObject.NULL)
                .put("f", a.full)
                .toString()
        }

    private fun parse(json: String): Art? = try {
        val o = JSONObject(json)
        if (o.length() == 0) NONE else Art(o.str("p"), o.str("b"), o.str("l"), o.optBoolean("f"))
    } catch (e: Exception) {
        null
    }
}
