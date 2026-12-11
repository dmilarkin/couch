package app.couch.tv

import android.content.Intent
import android.content.pm.PackageInstaller
import android.app.PendingIntent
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
                var expected = -1L
                app.http.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) throw IllegalStateException("Download failed (${r.code})")
                    val body = r.body ?: throw IllegalStateException("Empty download")
                    val size = body.contentLength()
                    expected = size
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
                // Make sure the whole file arrived and is a real app before handing it over.
                if (part.length() < 100_000 || (expected > 0 && part.length() != expected)) {
                    throw IllegalStateException("The download stopped part way. Try again.")
                }
                @Suppress("DEPRECATION")
                val info = ctx.packageManager.getPackageArchiveInfo(part.path, 0)
                    ?: throw IllegalStateException("The download is damaged. Try again.")
                apk.delete()
                part.renameTo(apk)
                CrashLog.note("Update downloaded: ${info.versionName} (${apk.length() / 1024} KB)")
                _state.update { it.copy(phase = Phase.Installing, percent = 100) }
                try {
                    installWithSession(apk)
                } catch (e: Exception) {
                    // Older or unusual TVs: fall back to the system installer screen.
                    CrashLog.note("Install session failed (${e.message}), using the installer screen")
                    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", apk)
                    val intent = Intent(Intent.ACTION_VIEW)
                        .setDataAndType(uri, "application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    ctx.startActivity(intent)
                }
            } catch (e: Exception) {
                _state.update { it.copy(phase = Phase.Failed, message = e.message ?: "Update failed") }
            }
        }
    }

    /**
     * Installs through Android's own installer service, the way app stores do, rather than asking
     * another app to open the file (which some TVs report as a broken package). The TV still asks
     * you to confirm; the answer comes back to UpdateReceiver.
     */
    private fun installWithSession(apk: File) {
        val pi = app.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(app.packageName)
        if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        val id = pi.createSession(params)
        pi.openSession(id).use { s ->
            apk.inputStream().use { input ->
                s.openWrite("couch.apk", 0, apk.length()).use { out ->
                    input.copyTo(out, 64 * 1024)
                    s.fsync(out)
                }
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val pending = PendingIntent.getBroadcast(app, id, Intent(app, UpdateReceiver::class.java).setPackage(app.packageName), flags)
            s.commit(pending.intentSender)
        }
    }

    /** The installer said no: show why, in plain words. */
    fun installFailed(status: Int, message: String?) {
        val why = when (status) {
            PackageInstaller.STATUS_FAILURE_ABORTED -> "Install cancelled."
            PackageInstaller.STATUS_FAILURE_STORAGE -> "Not enough space on the TV for the update."
            PackageInstaller.STATUS_FAILURE_CONFLICT ->
                "The TV refused the update because it's signed differently from the installed Couch. Install it once with the Downloader app; after that, updates from here work."
            PackageInstaller.STATUS_FAILURE_INVALID -> "The update file was damaged. Try again."
            else -> "The update didn't install" + (message?.let { ": $it" } ?: ".")
        }
        CrashLog.note("Update install failed ($status): ${message ?: "-"}")
        _state.update { it.copy(phase = Phase.Failed, message = why) }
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
