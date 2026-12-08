package app.couch.tv.data

import app.couch.tv.CouchApp
import app.couch.tv.CrashLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Backup and restore from the phone. A backup holds your login, keys and settings, what you
 * watched and where you stopped, My List, Plan to Watch, favorite channels and any profiles.
 * The library itself isn't in it: it downloads again from the provider.
 */
class Backup(private val app: CouchApp) {

    /** Watching data of whoever is using Couch now. */
    suspend fun personal(): JSONObject = withContext(Dispatchers.IO) {
        val db = app.db
        JSONObject()
            .put("progress", JSONArray().apply { db.progress().all().forEach { put(progressJson(it)) } })
            .put("favorites", JSONArray().apply { db.favorites().all().forEach { put(JSONObject().put("itemId", it.itemId).put("addedAt", it.addedAt)) } })
            .put("watchlist", JSONArray().apply { db.watchlist().all().forEach { put(JSONObject().put("itemId", it.itemId).put("addedAt", it.addedAt)) } })
            .put("prefs", app.prefs.exportPersonal())
    }

    /**
     * Puts watching data back. replace = true swaps it in whole (profiles); otherwise it's merged,
     * keeping whichever position is newer.
     */
    suspend fun restorePersonal(o: JSONObject?, replace: Boolean): Int = withContext(Dispatchers.IO) {
        val db = app.db
        if (replace) {
            db.progress().clearAll()
            db.favorites().clearAll()
            db.watchlist().clearAll()
        }
        var n = 0
        o?.optJSONArray("progress")?.let { a ->
            for (i in 0 until a.length()) {
                val p = a.optJSONObject(i)?.let(::progressFrom) ?: continue
                val old = if (replace) null else db.progress().get(p.id)
                if (old == null || old.updatedAt < p.updatedAt) {
                    db.progress().upsert(p)
                    n++
                }
            }
        }
        o?.optJSONArray("favorites")?.let { a ->
            for (i in 0 until a.length()) {
                val f = a.optJSONObject(i) ?: continue
                val id = f.optString("itemId").takeIf { it.isNotBlank() } ?: continue
                db.favorites().add(Favorite(id, f.optLong("addedAt", System.currentTimeMillis())))
                n++
            }
        }
        o?.optJSONArray("watchlist")?.let { a ->
            for (i in 0 until a.length()) {
                val w = a.optJSONObject(i) ?: continue
                val id = w.optString("itemId").takeIf { it.isNotBlank() } ?: continue
                db.watchlist().add(Watchlist(id, w.optLong("addedAt", System.currentTimeMillis())))
                n++
            }
        }
        app.prefs.importPersonal(o?.optJSONObject("prefs"), replace)
        n
    }

    /** The whole backup file. */
    suspend fun full(): JSONObject = JSONObject()
        .put("app", "couch")
        .put("version", 1)
        .put("createdAt", System.currentTimeMillis())
        .put("settings", app.prefs.exportSettings())
        .put("personal", personal())
        .put("profiles", app.profiles.export())

    /** Restores a backup over what's on the TV. Returns a short summary for the phone. */
    suspend fun restore(o: JSONObject): String {
        if (o.optString("app") != "couch") throw IllegalArgumentException("That file isn't a Couch backup")
        val credsBefore = app.prefs.config.value.creds()
        o.optJSONObject("settings")?.let { app.prefs.importSettings(it) }
        o.optJSONObject("profiles")?.let { app.profiles.import(it) }
        val p = o.optJSONObject("personal")
        val n = restorePersonal(p, replace = false)
        app.repo.refreshWatched()
        app.bus.refreshHome()
        val credsAfter = app.prefs.config.value.creds()
        if (credsAfter != null && credsAfter != credsBefore) app.sync.start()
        CrashLog.note("Backup restored")
        val positions = p?.optJSONArray("progress")?.length() ?: 0
        val listed = (p?.optJSONArray("favorites")?.length() ?: 0) + (p?.optJSONArray("watchlist")?.length() ?: 0)
        return buildString {
            append("Restored settings and keys")
            if (positions > 0) append(", $positions watch positions")
            if (listed > 0) append(", $listed titles in your lists")
            if (n == 0 && positions + listed > 0) append(" (the TV already had all of it)")
            if (credsAfter != null && credsAfter != credsBefore) append(". The library is downloading for the restored login")
            append(".")
        }
    }

    private fun progressJson(p: Progress) = JSONObject()
        .put("id", p.id)
        .put("kind", p.kind)
        .put("itemId", p.itemId)
        .put("episodeId", p.episodeId)
        .put("title", p.title)
        .put("subtitle", p.subtitle)
        .put("image", p.image)
        .put("positionMs", p.positionMs)
        .put("durationMs", p.durationMs)
        .put("updatedAt", p.updatedAt)
        .put("season", p.season)
        .put("episode", p.episode)
        .put("finished", p.finished)
        .put("upNext", p.upNext)

    private fun progressFrom(o: JSONObject): Progress? {
        val id = o.optString("id").takeIf { it.isNotBlank() } ?: return null
        fun opt(k: String) = if (o.isNull(k)) null else o.optString(k).takeIf { it.isNotEmpty() }
        return Progress(
            id = id,
            kind = o.optString("kind", "movie"),
            itemId = o.optString("itemId"),
            episodeId = opt("episodeId"),
            title = o.optString("title"),
            subtitle = opt("subtitle"),
            image = opt("image"),
            positionMs = o.optLong("positionMs"),
            durationMs = o.optLong("durationMs"),
            updatedAt = o.optLong("updatedAt"),
            season = o.optInt("season"),
            episode = o.optInt("episode"),
            finished = o.optBoolean("finished"),
            upNext = o.optBoolean("upNext"),
        )
    }
}
