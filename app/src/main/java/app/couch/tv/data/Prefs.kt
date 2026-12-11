package app.couch.tv.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import kotlin.random.Random

data class Config(
    val server: String = "",
    val username: String = "",
    val password: String = "",
    val tmdbKey: String = "",
    val omdbKey: String = "",
    val osKey: String = "",
    val osUser: String = "",
    val osPass: String = "",
    val subLang: String = "en",
    val prefLang: String = "English",
    val userAgent: String = DEFAULT_UA,
    val liveFormat: String = "m3u8",
    val autoplayNext: Boolean = true,
    val showAdult: Boolean = false,
    /** Languages switched off in the library filter. "?" means items with no language tag. */
    val hiddenLangs: Set<String> = emptySet(),
    /** Provider categories switched off, stored as "kind:categoryId" (e.g. "movie:42"). */
    val hiddenCats: Set<String> = emptySet(),
    /** Set once the user has been through the language picker after the first sync. */
    val filterChosen: Boolean = false,
    /** When on, only phones that scanned the QR code (which carries a secret) can use the remote. */
    val requirePairing: Boolean = false,
    /** Open Couch automatically when the TV turns on or wakes from standby. */
    val autoStart: Boolean = false,
    /** Play a quiet preview in a window on movie and series pages. */
    val previews: Boolean = true,
    /** Movies and Series tabs leave out what you've watched. */
    val hideWatched: Boolean = false,
    /** Switch the TV's refresh rate to suit the video (24 Hz films, 50 Hz European TV). */
    val matchFrameRate: Boolean = true,
    /** Subtitle text size: 0 small, 1 medium, 2 large, 3 extra large. */
    val subSize: Int = 1,
    /** Subtitles on a dark box instead of outlined text. */
    val subBox: Boolean = false,
    /** Get subtitles in your language from OpenSubtitles when a title has none. */
    val autoSubs: Boolean = true,
    /** Moves the sound against the picture: above 0 the sound comes later, below 0 earlier. */
    val audioOffsetMs: Int = 0,
    /** Home rows in your order (ids); rows not listed follow in their usual place. */
    val homeOrder: List<String> = emptyList(),
    /** Home rows you switched off. */
    val homeHidden: Set<String> = emptySet(),
) {
    val isConfigured: Boolean get() = server.isNotBlank() && username.isNotBlank()

    fun isHidden(kind: String, categoryId: String, lang: String?): Boolean =
        hiddenCats.contains("$kind:$categoryId") || hiddenLangs.contains(lang ?: "?")
    fun creds(): Creds? = if (isConfigured) Creds(server, username, password) else null

    companion object {
        const val DEFAULT_UA = "VLC/3.0.20 LibVLC/3.0.20"
        const val AUDIO_OFFSET_MAX = 2000
    }
}

data class Account(
    val status: String,
    val expires: Long?,
    val maxConnections: Int,
    val activeConnections: Int,
    val formats: List<String>,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("status", status)
        .put("expires", expires ?: JSONObject.NULL)
        .put("maxConnections", maxConnections)
        .put("activeConnections", activeConnections)
        .put("formats", org.json.JSONArray(formats))

    companion object {
        fun fromJson(s: String?): Account? = try {
            if (s.isNullOrBlank()) null else {
                val o = JSONObject(s)
                val f = o.optJSONArray("formats")
                Account(
                    status = o.optString("status"),
                    expires = if (o.isNull("expires")) null else o.optLong("expires"),
                    maxConnections = o.optInt("maxConnections"),
                    activeConnections = o.optInt("activeConnections"),
                    formats = if (f == null) emptyList() else (0 until f.length()).map { f.optString(it) },
                )
            }
        } catch (e: Exception) {
            null
        }
    }
}

class Prefs(ctx: Context) {
    companion object {
        /** Passing state that shouldn't travel to another TV or be restored over newer values. */
        val NOT_BACKED_UP = setOf(
            "osToken", "osTokenAt", "remoteToken", "lastSync", "catalogVersion", "omdbDay", "omdbUsed",
            "keyCheck", "keyCheckAt",
        )

        /** Per-person data: travels with your watching data (and swaps with profiles). */
        val PERSONAL = setOf("cwDismissed", "newEpisodes", "liveTime", "subChoices")
    }

    private val sp = ctx.getSharedPreferences("couch", Context.MODE_PRIVATE)
    private val _config = MutableStateFlow(load())
    val config: StateFlow<Config> = _config

    fun update(block: (Config) -> Config) {
        val c = block(_config.value)
        save(c)
        _config.value = c
    }

    private fun s(key: String, def: String = ""): String = sp.getString(key, def) ?: def

    private fun load() = Config(
        server = s("server"),
        username = s("username"),
        password = s("password"),
        tmdbKey = s("tmdbKey"),
        omdbKey = s("omdbKey"),
        osKey = s("osKey"),
        osUser = s("osUser"),
        osPass = s("osPass"),
        subLang = s("subLang", "en"),
        prefLang = s("prefLang", "English"),
        userAgent = s("userAgent", Config.DEFAULT_UA).ifBlank { Config.DEFAULT_UA },
        liveFormat = s("liveFormat", "m3u8"),
        autoplayNext = sp.getBoolean("autoplayNext", true),
        showAdult = sp.getBoolean("showAdult", false),
        hiddenLangs = (sp.getStringSet("hiddenLangs", null) ?: emptySet()).toSet(),
        hiddenCats = (sp.getStringSet("hiddenCats", null) ?: emptySet()).toSet(),
        filterChosen = sp.getBoolean("filterChosen", false),
        requirePairing = sp.getBoolean("requirePairing", false),
        autoStart = sp.getBoolean("autoStart", false),
        previews = sp.getBoolean("previews", true),
        hideWatched = sp.getBoolean("hideWatched", false),
        matchFrameRate = sp.getBoolean("matchFrameRate", true),
        subSize = sp.getInt("subSize", 1).coerceIn(0, 3),
        subBox = sp.getBoolean("subBox", false),
        autoSubs = sp.getBoolean("autoSubs", true),
        audioOffsetMs = sp.getInt("audioOffsetMs", 0).coerceIn(-Config.AUDIO_OFFSET_MAX, Config.AUDIO_OFFSET_MAX),
        homeOrder = s("homeOrder").split(',').filter { it.isNotBlank() },
        homeHidden = (sp.getStringSet("homeHidden", null) ?: emptySet()).toSet(),
    )

    private fun save(c: Config) {
        sp.edit()
            .putString("server", c.server)
            .putString("username", c.username)
            .putString("password", c.password)
            .putString("tmdbKey", c.tmdbKey)
            .putString("omdbKey", c.omdbKey)
            .putString("osKey", c.osKey)
            .putString("osUser", c.osUser)
            .putString("osPass", c.osPass)
            .putString("subLang", c.subLang)
            .putString("prefLang", c.prefLang)
            .putString("userAgent", c.userAgent)
            .putString("liveFormat", c.liveFormat)
            .putBoolean("autoplayNext", c.autoplayNext)
            .putBoolean("showAdult", c.showAdult)
            .putStringSet("hiddenLangs", HashSet(c.hiddenLangs))
            .putStringSet("hiddenCats", HashSet(c.hiddenCats))
            .putBoolean("filterChosen", c.filterChosen)
            .putBoolean("requirePairing", c.requirePairing)
            .putBoolean("autoStart", c.autoStart)
            .putBoolean("previews", c.previews)
            .putBoolean("hideWatched", c.hideWatched)
            .putBoolean("matchFrameRate", c.matchFrameRate)
            .putInt("subSize", c.subSize)
            .putBoolean("subBox", c.subBox)
            .putBoolean("autoSubs", c.autoSubs)
            .putInt("audioOffsetMs", c.audioOffsetMs)
            .putString("homeOrder", c.homeOrder.joinToString(","))
            .putStringSet("homeHidden", HashSet(c.homeHidden))
            .apply()
    }

    /** Whether you last had subtitles on. New titles start the same way. */
    var subsOn: Boolean
        get() = sp.getBoolean("subsOn", false)
        set(v) = sp.edit().putBoolean("subsOn", v).apply()

    // ------------------------------------------------------------------ backup

    /** Settings, keys, login and learned skips, for a backup. Leaves out passing state and your watching data. */
    fun exportSettings(): JSONObject {
        val o = JSONObject()
        for ((k, v) in sp.all) {
            if (k in NOT_BACKED_UP || k in PERSONAL) continue
            val e = when (v) {
                is String -> JSONObject().put("s", v)
                is Boolean -> JSONObject().put("b", v)
                is Int -> JSONObject().put("i", v)
                is Long -> JSONObject().put("l", v)
                is Float -> JSONObject().put("f", v.toDouble())
                is Set<*> -> JSONObject().put("set", JSONArray(v.map { it.toString() }))
                else -> null
            }
            if (e != null) o.put(k, e)
        }
        return o
    }

    fun importSettings(o: JSONObject) {
        val ed = sp.edit()
        for (k in o.keys()) {
            if (k in NOT_BACKED_UP || k in PERSONAL) continue
            val e = o.optJSONObject(k) ?: continue
            when {
                e.has("s") -> ed.putString(k, e.optString("s"))
                e.has("b") -> ed.putBoolean(k, e.optBoolean("b"))
                e.has("i") -> ed.putInt(k, e.optInt("i"))
                e.has("l") -> ed.putLong(k, e.optLong("l"))
                e.has("f") -> ed.putFloat(k, e.optDouble("f").toFloat())
                e.has("set") -> e.optJSONArray("set")?.let { a -> ed.putStringSet(k, (0 until a.length()).map { a.optString(it) }.toSet()) }
            }
        }
        ed.commit()
        _config.value = load()
    }

    /** The watching data kept in settings (removed from Continue Watching, new-episode marks). */
    fun exportPersonal(): JSONObject = JSONObject()
        .put("cwDismissed", JSONObject(sp.getString("cwDismissed", null) ?: "{}"))
        .put("newEpisodes", JSONArray(newEpisodes.toList()))
        .put("liveTime", jsonMap("liveTime"))
        .put("subChoices", jsonMap("subChoices"))

    fun importPersonal(o: JSONObject?, replace: Boolean) {
        val dismissed = if (replace) JSONObject() else JSONObject(sp.getString("cwDismissed", null) ?: "{}")
        o?.optJSONObject("cwDismissed")?.let { d -> d.keys().forEach { k -> dismissed.put(k, d.optLong(k)) } }
        val fresh = (if (replace) emptySet() else newEpisodes) +
            (o?.optJSONArray("newEpisodes")?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList())
        val times = if (replace) JSONObject() else jsonMap("liveTime")
        o?.optJSONObject("liveTime")?.let { t -> t.keys().forEach { k -> times.put(k, maxOf(times.optLong(k), t.optLong(k))) } }
        val subs = if (replace) JSONObject() else jsonMap("subChoices")
        o?.optJSONObject("subChoices")?.let { t -> t.keys().forEach { k -> t.optJSONObject(k)?.let { subs.put(k, it) } } }
        sp.edit()
            .putString("cwDismissed", dismissed.toString())
            .putStringSet("newEpisodes", HashSet(fresh))
            .putString("liveTime", times.toString())
            .putString("subChoices", subs.toString())
            .commit()
    }

    private fun jsonMap(key: String): JSONObject = try {
        JSONObject(sp.getString(key, null) ?: "{}")
    } catch (e: Exception) {
        JSONObject()
    }

    // ------------------------------------------------------------------ live TV watch time

    /** Seconds watched per channel, for the automatic Most watched list. */
    fun liveTimes(): Map<String, Long> {
        val o = jsonMap("liveTime")
        return o.keys().asSequence().associateWith { o.optLong(it) }
    }

    fun addLiveTime(channelId: String, seconds: Long) {
        val o = jsonMap("liveTime")
        o.put(channelId, o.optLong(channelId) + seconds)
        sp.edit().putString("liveTime", o.toString()).apply()
    }

    // ------------------------------------------------------------------ subtitles per title

    /** The subtitles you picked for a movie or series, to use again when you come back to it. */
    fun subChoice(key: String): SubChoice? = jsonMap("subChoices").optJSONObject(key)?.let { SubChoice.from(it) }

    fun saveSubChoice(key: String, choice: SubChoice) {
        val o = jsonMap("subChoices")
        o.remove(key)
        o.put(key, choice.toJson())
        // Keep the most recent few hundred.
        val keys = o.keys().asSequence().toList()
        if (keys.size > 300) keys.take(keys.size - 300).forEach { o.remove(it) }
        sp.edit().putString("subChoices", o.toString()).apply()
    }

    /** The last few searches you opened something from, newest first. */
    val recentSearches: List<String>
        get() = (sp.getString("recentSearches", null) ?: "").split('\n').filter { it.isNotBlank() }

    fun addRecentSearch(q: String) {
        val t = q.trim().take(60)
        if (t.length < 2) return
        val list = (listOf(t) + recentSearches.filter { !it.equals(t, ignoreCase = true) }).take(8)
        sp.edit().putString("recentSearches", list.joinToString("\n")).apply()
    }

    fun clearRecentSearches() {
        sp.edit().remove("recentSearches").apply()
    }

    var lastSync: Long
        get() = sp.getLong("lastSync", 0L)
        set(v) {
            sp.edit().putLong("lastSync", v).apply()
        }

    var account: Account?
        get() = Account.fromJson(sp.getString("account", null))
        set(v) {
            sp.edit().putString("account", v?.toJson()?.toString()).apply()
        }

    var osToken: String?
        get() = sp.getString("osToken", null)
        set(v) {
            sp.edit().putString("osToken", v).putLong("osTokenAt", System.currentTimeMillis()).apply()
        }

    val osTokenAt: Long get() = sp.getLong("osTokenAt", 0L)

    /** Bumped when the title parser changes, so the library gets re-read with the new rules. */
    var catalogVersion: Int
        get() = sp.getInt("catalogVersion", 0)
        set(v) {
            sp.edit().putInt("catalogVersion", v).apply()
        }

    /** OMDb's free plan allows 1,000 lookups a day; keep Couch's own use well below that. */
    // OMDb's free key allows 1,000 a day; leave room for details pages and the key check.
    fun takeOmdbBudget(maxPerDay: Int = 600): Boolean {
        val day = (System.currentTimeMillis() / 86_400_000L).toInt()
        val used = if (sp.getInt("omdbDay", -1) == day) sp.getInt("omdbUsed", 0) else 0
        if (used >= maxPerDay) return false
        sp.edit().putInt("omdbDay", day).putInt("omdbUsed", used + 1).apply()
        return true
    }

    /** Titles taken off Continue Watching, with when. Watching one again brings it back. */
    var continueDismissed: Map<String, Long>
        get() = try {
            val o = JSONObject(sp.getString("cwDismissed", null) ?: "{}")
            o.keys().asSequence().associateWith { o.optLong(it) }
        } catch (e: Exception) {
            emptyMap()
        }
        set(v) {
            val o = JSONObject()
            v.entries.sortedByDescending { it.value }.take(300).forEach { o.put(it.key, it.value) }
            sp.edit().putString("cwDismissed", o.toString()).apply()
        }

    /**
     * Learned per series: where the intro is (you skipped it once) and how much is left when the
     * credits start (you moved on early once). Milliseconds; -1 = not known yet.
     */
    data class Skips(val introStart: Long = -1, val introEnd: Long = -1, val creditsLeft: Long = -1)

    fun skips(seriesId: String): Skips = try {
        val o = JSONObject(sp.getString("skips", null) ?: "{}").optJSONObject(seriesId)
        if (o == null) Skips() else Skips(o.optLong("is", -1), o.optLong("ie", -1), o.optLong("cl", -1))
    } catch (e: Exception) {
        Skips()
    }

    fun saveSkips(seriesId: String, s: Skips) {
        val all = try {
            JSONObject(sp.getString("skips", null) ?: "{}")
        } catch (e: Exception) {
            JSONObject()
        }
        all.put(seriesId, JSONObject().put("is", s.introStart).put("ie", s.introEnd).put("cl", s.creditsLeft))
        sp.edit().putString("skips", all.toString()).apply()
    }

    /** Movies: how much was left when you last stopped for the credits. */
    var movieCreditsLeft: Long
        get() = sp.getLong("movieCreditsLeft", -1L)
        set(v) {
            sp.edit().putLong("movieCreditsLeft", v).apply()
        }

    /** Episodes that arrived after you'd caught up ("New episode" in Continue Watching). */
    var newEpisodes: Set<String>
        get() = (sp.getStringSet("newEpisodes", null) ?: emptySet()).toSet()
        set(v) {
            sp.edit().putStringSet("newEpisodes", HashSet(v.take(200))).apply()
        }

    /** When the API keys were last used to keep them active, and what happened. */
    var keyCheckAt: Long
        get() = sp.getLong("keyCheckAt", 0L)
        set(v) {
            sp.edit().putLong("keyCheckAt", v).apply()
        }

    var keyCheck: String
        get() = sp.getString("keyCheck", "") ?: ""
        set(v) {
            sp.edit().putString("keyCheck", v).apply()
        }

    /** Short secret embedded in the QR code so only your phone can control the TV. */
    val remoteToken: String by lazy {
        sp.getString("remoteToken", null) ?: run {
            val alphabet = "abcdefghjkmnpqrstuvwxyz23456789"
            val t = (1..8).map { alphabet[Random.nextInt(alphabet.length)] }.joinToString("")
            sp.edit().putString("remoteToken", t).apply()
            t
        }
    }

    fun signOut() {
        update { it.copy(server = "", username = "", password = "", hiddenCats = emptySet(), filterChosen = false) }
        lastSync = 0L
        account = null
    }
}

/**
 * Subtitles picked for one movie or series: off, a track in the stream (by language and name),
 * or a file found online (by language, the file, the episode it was for, and any timing change).
 */
data class SubChoice(
    val off: Boolean = false,
    val language: String? = null,
    val label: String? = null,
    val online: Boolean = false,
    val fileId: Long = 0L,
    val forKey: String? = null,
    val offsetMs: Long = 0L,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("off", off)
        .put("language", language ?: JSONObject.NULL)
        .put("label", label ?: JSONObject.NULL)
        .put("online", online)
        .put("fileId", fileId)
        .put("forKey", forKey ?: JSONObject.NULL)
        .put("offsetMs", offsetMs)

    companion object {
        fun from(o: JSONObject) = SubChoice(
            off = o.optBoolean("off"),
            language = o.optString("language").takeIf { !o.isNull("language") && it.isNotBlank() },
            label = o.optString("label").takeIf { !o.isNull("label") && it.isNotBlank() },
            online = o.optBoolean("online"),
            fileId = o.optLong("fileId"),
            forKey = o.optString("forKey").takeIf { !o.isNull("forKey") && it.isNotBlank() },
            offsetMs = o.optLong("offsetMs"),
        )
    }
}
