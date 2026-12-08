package app.couch.tv.data

import android.content.Context
import app.couch.tv.CouchApp
import app.couch.tv.CrashLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class Profile(val id: String, val name: String)

data class ProfileState(
    val enabled: Boolean = false,
    val list: List<Profile> = emptyList(),
    val current: String = "",
    /** "Who's watching?" should show (Couch just opened, or came back after a while). */
    val askNow: Boolean = false,
) {
    val currentProfile: Profile? get() = list.firstOrNull { it.id == current }
}

/**
 * Profiles, off unless switched on. Each person has their own Continue Watching, watched marks,
 * My List, Plan to Watch and favorite channels; the library, keys and settings are shared.
 *
 * Only one person's data is in the database at a time. Switching saves the current person's
 * data to a file and loads the other person's, the same way a backup does.
 */
class Profiles(private val app: CouchApp) {

    private val sp = app.getSharedPreferences("couch-profiles", Context.MODE_PRIVATE)
    private val dir = File(app.filesDir, "profiles")
    private val lock = Mutex()
    private val _state = MutableStateFlow(load())
    val state: StateFlow<ProfileState> = _state

    private fun load(): ProfileState {
        val list = try {
            val a = JSONArray(sp.getString("list", null) ?: "[]")
            (0 until a.length()).mapNotNull { i ->
                val o = a.optJSONObject(i) ?: return@mapNotNull null
                Profile(o.optString("id"), o.optString("name")).takeIf { it.id.isNotBlank() }
            }
        } catch (e: Exception) {
            emptyList()
        }
        return ProfileState(
            enabled = sp.getBoolean("enabled", false) && list.isNotEmpty(),
            list = list,
            current = sp.getString("current", null) ?: list.firstOrNull()?.id ?: "",
        )
    }

    private fun save(s: ProfileState) {
        val a = JSONArray()
        s.list.forEach { a.put(JSONObject().put("id", it.id).put("name", it.name)) }
        sp.edit().putBoolean("enabled", s.enabled).putString("list", a.toString()).putString("current", s.current).commit()
        _state.value = s
    }

    private fun file(id: String) = File(dir, "$id.json")

    fun setEnabled(on: Boolean) {
        val s = _state.value
        if (on && s.list.isEmpty()) {
            save(ProfileState(enabled = true, list = listOf(Profile("p1", "Me")), current = "p1"))
        } else {
            save(s.copy(enabled = on, askNow = false))
        }
    }

    fun add(name: String): Profile {
        val s = _state.value
        val clean = name.trim().take(24).ifBlank { "Profile ${s.list.size + 1}" }
        val p = Profile("p" + System.currentTimeMillis().toString(36), clean)
        save(s.copy(list = s.list + p))
        return p
    }

    fun rename(id: String, name: String) {
        val s = _state.value
        val clean = name.trim().take(24).takeIf { it.isNotBlank() } ?: return
        save(s.copy(list = s.list.map { if (it.id == id) it.copy(name = clean) else it }))
    }

    /** Removes a profile and its data. The one in use can't be removed. */
    fun remove(id: String): Boolean {
        val s = _state.value
        if (id == s.current || s.list.none { it.id == id }) return false
        file(id).delete()
        save(s.copy(list = s.list.filter { it.id != id }))
        return true
    }

    /** Switches person: saves the current one's watching data and loads the other's. */
    suspend fun switchTo(id: String) = lock.withLock {
        val s = _state.value
        if (s.list.none { it.id == id }) return@withLock
        if (id == s.current) {
            _state.value = s.copy(askNow = false)
            return@withLock
        }
        withContext(Dispatchers.IO) {
            dir.mkdirs()
            file(s.current).writeText(app.backup.personal().toString())
            val next = file(id).takeIf { it.exists() }?.let {
                try {
                    JSONObject(it.readText())
                } catch (e: Exception) {
                    null
                }
            }
            app.backup.restorePersonal(next, replace = true)
        }
        save(s.copy(current = id, askNow = false))
        app.repo.refreshWatched()
        app.bus.refreshHome()
        CrashLog.note("Switched profile")
    }

    /** Called when Couch comes on screen: asks who's watching after a while away. */
    fun onScreen(awayMs: Long) {
        val s = _state.value
        if (s.enabled && s.list.size > 1 && awayMs > 30 * 60_000L) _state.value = s.copy(askNow = true)
    }

    fun dismissAsk() {
        _state.value = _state.value.copy(askNow = false)
    }

    /** For backups: the profiles and the saved data of the ones not in use. */
    suspend fun export(): JSONObject = withContext(Dispatchers.IO) {
        val s = _state.value
        val data = JSONObject()
        s.list.filter { it.id != s.current }.forEach { p ->
            file(p.id).takeIf { it.exists() }?.let {
                try {
                    data.put(p.id, JSONObject(it.readText()))
                } catch (e: Exception) {
                    // skip a damaged file
                }
            }
        }
        val a = JSONArray()
        s.list.forEach { a.put(JSONObject().put("id", it.id).put("name", it.name)) }
        JSONObject().put("enabled", s.enabled).put("current", s.current).put("list", a).put("data", data)
    }

    /** Restores profiles from a backup. The restored current person's data comes in with the backup itself. */
    suspend fun import(o: JSONObject) = withContext(Dispatchers.IO) {
        val a = o.optJSONArray("list") ?: return@withContext
        val list = (0 until a.length()).mapNotNull { i ->
            a.optJSONObject(i)?.let { Profile(it.optString("id"), it.optString("name")) }?.takeIf { it.id.isNotBlank() }
        }
        if (list.isEmpty()) return@withContext
        dir.mkdirs()
        val data = o.optJSONObject("data")
        data?.keys()?.forEach { id -> data.optJSONObject(id)?.let { file(id).writeText(it.toString()) } }
        val current = o.optString("current").takeIf { id -> list.any { it.id == id } } ?: list.first().id
        save(ProfileState(enabled = o.optBoolean("enabled", true), list = list, current = current))
    }
}
