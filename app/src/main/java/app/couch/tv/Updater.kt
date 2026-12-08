package app.couch.tv

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.Request
import org.json.JSONObject
import java.io.File

/**
 * Updates Couch from the "latest" GitHub release: checks which build is newest, downloads
 * couch.apk and hands it to Android's installer. The TV asks you to confirm the install.
 */
class Updater(private val app: CouchApp) {

    companion object {
        const val OWNER = "dmilarkin"
        const val REPO = "couch"
        const val APK_URL = "https://github.com/$OWNER/$REPO/releases/download/latest/couch.apk"
        private const val RELEASE_API = "https://api.github.com/repos/$OWNER/$REPO/releases/tags/latest"
        private const val CHECK_EVERY_MS = 6L * 3600_000
    }

    enum class Phase { Idle, Checking, UpToDate, Available, Unknown, Downloading, NeedsPermission, Installing, Failed }

    data class State(
        val phase: Phase = Phase.Idle,
        /** Build number of the newest release, 0 if it couldn't be read. */
        val latest: Int = 0,
        /** When the newest release was published, e.g. "Dec 8, 2026". */
        val published: String? = null,
        val percent: Int = 0,
        val message: String? = null,
        val checkedAt: Long = 0L,
    ) {
        val busy: Boolean get() = phase == Phase.Checking || phase == Phase.Downloading
    }

    /** The build number of the Couch that's running (GitHub's run number when it was built). */
    val current: Int = BuildConfig.VERSION_CODE

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    private var job: Job? = null

    /** Quietly checks for a new build now and then (called when Couch opens). */
    fun checkIfDue() {
        if (System.currentTimeMillis() - _state.value.checkedAt > CHECK_EVERY_MS) check()
    }

    fun check() {
        if (_state.value.busy) return
        _state.update { it.copy(phase = Phase.Checking, message = null) }
        job = app.scope.launch(Dispatchers.IO) {
            try {
                val req = Request.Builder().url(RELEASE_API)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "Couch")
                    .build()
                val o = app.http.newCall(req).execute().use { r ->
                    if (r.code == 404) throw IllegalStateException("No release found yet. Run the GitHub build once.")
                    if (!r.isSuccessful) throw IllegalStateException("GitHub answered ${r.code}")
                    JSONObject(r.body?.string() ?: "{}")
                }
                // The build workflow names the release "Build 45".
                val text = o.optString("name") + " " + o.optString("body")
                val latest = Regex("""Build (\d+)""").find(text)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                val published = o.optString("published_at").take(10).takeIf { it.length == 10 }?.let(::prettyDate)
                val phase = when {
                    latest == 0 -> Phase.Unknown
                    latest > current -> Phase.Available
                    else -> Phase.UpToDate
                }
                _state.value = State(phase, latest, published, checkedAt = System.currentTimeMillis())
            } catch (e: Exception) {
                _state.value = State(Phase.Failed, message = e.message ?: "Couldn't reach GitHub", checkedAt = System.currentTimeMillis())
            }
        }
    }

    /** Downloads the newest couch.apk and opens the installer. */
    fun install() {
        if (_state.value.busy) return
        val ctx = app
        if (Build.VERSION.SDK_INT >= 26 && !ctx.packageManager.canRequestPackageInstalls()) {
            _state.update { it.copy(phase = Phase.NeedsPermission, message = null) }
            openInstallPermission()
            return
        }
        _state.update { it.copy(phase = Phase.Downloading, percent = 0, message = null) }
        job = app.scope.launch(Dispatchers.IO) {
            try {
                val dir = File(ctx.cacheDir, "updates").apply { mkdirs() }
                val apk = File(dir, "couch.apk")
                val part = File(dir, "couch.apk.part")
                val req = Request.Builder().url(APK_URL).header("User-Agent", "Couch").build()
                app.http.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) throw IllegalStateException("Download failed (${r.code})")
                    val body = r.body ?: throw IllegalStateException("Empty download")
                    val size = body.contentLength()
                    body.byteStream().use { input ->
                        part.outputStream().use { out ->
                            val buf = ByteArray(64 * 1024)
                            var got = 0L
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                got += n
                                if (size > 0) _state.update { it.copy(percent = (got * 100 / size).toInt()) }
                            }
                        }
                    }
                }
                if (part.length() < 100_000) throw IllegalStateException("The download looks broken. Try again.")
                apk.delete()
                part.renameTo(apk)
                _state.update { it.copy(phase = Phase.Installing, percent = 100) }
                val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", apk)
                val intent = Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(intent)
            } catch (e: Exception) {
                _state.update { it.copy(phase = Phase.Failed, message = e.message ?: "Update failed") }
            }
        }
    }

    /** Opens the TV setting that lets Couch install apps. Returns false if the TV has no such screen. */
    fun openInstallPermission(): Boolean = try {
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        app.startActivity(intent)
        true
    } catch (e: Exception) {
        _state.update {
            it.copy(
                phase = Phase.Failed,
                message = "Allow Couch to install apps in the TV's Settings: Apps > Security & restrictions > Unknown sources.",
            )
        }
        false
    }

    /** Called when Couch comes back to the front, e.g. after the install-permission screen. */
    fun onResume() {
        if (_state.value.phase == Phase.NeedsPermission &&
            (Build.VERSION.SDK_INT < 26 || app.packageManager.canRequestPackageInstalls())
        ) {
            _state.update { it.copy(phase = Phase.Available) }
        }
    }

    private fun prettyDate(iso: String): String = try {
        val d = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).parse(iso)
        java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(d!!)
    } catch (e: Exception) {
        iso
    }

    /** One line for Settings screens. */
    fun summary(s: State = _state.value): String = when (s.phase) {
        Phase.Idle -> "You have build $current"
        Phase.Checking -> "Checking GitHub…"
        Phase.UpToDate -> "Up to date (build $current)"
        Phase.Available -> "Build ${s.latest} is ready${s.published?.let { ", published $it" } ?: ""}. You have build $current."
        Phase.Unknown -> "Latest release${s.published?.let { " from $it" } ?: ""}. You have build $current."
        Phase.Downloading -> "Downloading… ${s.percent}%"
        Phase.NeedsPermission -> "Allow Couch to install apps on the screen that opened, then press Back and choose Update again"
        Phase.Installing -> "Opening the installer. Confirm with Install on the TV."
        Phase.Failed -> s.message ?: "Something went wrong"
    }
}
