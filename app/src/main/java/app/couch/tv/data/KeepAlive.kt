package app.couch.tv.data

import app.couch.tv.CouchApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONObject

/**
 * Uses each API key once when Couch opens (at most every 12 hours), so keys that expire when
 * unused (OpenSubtitles drops them after a month) stay active. Also records whether each key
 * works, which the phone shows in Settings.
 */
object KeepAlive {

    private const val EVERY_MS = 12L * 3600_000

    fun run(app: CouchApp, force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - app.prefs.keyCheckAt < EVERY_MS) return
        app.prefs.keyCheckAt = now
        app.scope.launch(Dispatchers.IO) {
            val cfg = app.prefs.config.value
            val results = ArrayList<String>()
            if (cfg.tmdbKey.isNotBlank()) {
                results += "TMDB " + if (app.meta.tmdb("configuration") != null) "OK" else "not working"
            }
            if (cfg.omdbKey.isNotBlank()) {
                results += "OMDb " + if (omdb(app, cfg.omdbKey.trim())) "OK" else "not working"
            }
            if (cfg.osKey.isNotBlank()) {
                results += "OpenSubtitles " + (app.subs.ping() ?: "not working")
            }
            app.prefs.keyCheck = results.joinToString(" · ")
        }
    }

    private fun omdb(app: CouchApp, key: String): Boolean = try {
        if (!app.prefs.takeOmdbBudget()) {
            true // Budget used up today means the key has been in use anyway.
        } else {
            val url = "https://www.omdbapi.com/".toHttpUrl().newBuilder()
                .addQueryParameter("i", "tt0111161")
                .addQueryParameter("apikey", key)
                .build()
            app.http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                r.isSuccessful && JSONObject(r.body?.string() ?: "{}").optString("Response") == "True"
            }
        }
    } catch (e: Exception) {
        false
    }
}
