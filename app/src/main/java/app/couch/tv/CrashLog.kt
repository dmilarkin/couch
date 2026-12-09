package app.couch.tv

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

/**
 * Problem reports you can send from the phone (Settings > Problem report).
 *
 * - Java crashes are caught directly.
 * - Crashes Java never sees (in the TV's video decoder, freezes Android closed as "not
 *   responding", or Android closing Couch for memory) are read from Android's own record the
 *   next time Couch opens (Android 11 and later).
 * - A short trail of what Couch was doing (playing which channel, errors, memory) goes with each
 *   report. It never includes your login or stream addresses.
 */
object CrashLog {
    private var crashFile: File? = null
    private var errorFile: File? = null
    private var trailFile: File? = null
    private var prevTrailFile: File? = null
    private var unseenFile: File? = null
    private var stateFile: File? = null

    private val trail = ArrayDeque<String>()
    private const val TRAIL_MAX = 160
    private val clock = SimpleDateFormat("HH:mm:ss", Locale.US)
    private val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

    fun install(app: Application) {
        val dir = app.filesDir
        crashFile = File(dir, "last-crash.txt")
        errorFile = File(dir, "last-error.txt")
        trailFile = File(dir, "trail.txt")
        prevTrailFile = File(dir, "trail-prev.txt")
        unseenFile = File(dir, "crash-unseen")
        stateFile = File(dir, "exit-check.txt")
        // Keep the previous run's trail: it explains a crash we only learn about now.
        try {
            trailFile?.takeIf { it.exists() }?.let { t -> prevTrailFile?.let { p -> p.delete(); t.renameTo(p) } }
        } catch (e: Exception) {
            // ignore
        }
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            note("CRASH ${e.javaClass.simpleName}: ${e.message}")
            writeCrash(header("Couch crashed") + e.stackTraceToString() + trailSection(currentTrail()))
            previous?.uncaughtException(thread, e)
        }
        note("Couch started (Android ${Build.VERSION.SDK_INT}, ${Build.MANUFACTURER} ${Build.MODEL})")
        checkExitReasons(app)
    }

    /** Adds a line to the trail. Cheap; safe from any thread. */
    fun note(line: String) {
        synchronized(trail) {
            trail.addLast("${clock.format(Date())} $line")
            while (trail.size > TRAIL_MAX) trail.removeFirst()
        }
    }

    /** An error the app caught and survived (e.g. the provider timing out). */
    fun note(e: Throwable) {
        note("Recovered from ${e.javaClass.simpleName}: ${e.message}")
        write(errorFile, header("Error Couch recovered from") + e.stackTraceToString())
    }

    /** Saves the trail to disk, so it survives a crash Java never sees. Call every few seconds while playing. */
    fun flush() {
        val text = currentTrail()
        try {
            trailFile?.writeText(text)
        } catch (e: Exception) {
            // ignore
        }
    }

    fun memoryLine(ctx: Context): String {
        val rt = Runtime.getRuntime()
        val used = (rt.totalMemory() - rt.freeMemory()) / 1_048_576
        val max = rt.maxMemory() / 1_048_576
        val mi = ActivityManager.MemoryInfo()
        (ctx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.getMemoryInfo(mi)
        return "Memory: app $used of $max MB, TV free ${mi.availMem / 1_048_576} MB" + if (mi.lowMemory) " (LOW)" else ""
    }

    fun crash(): String? = read(crashFile)
    fun lastError(): String? = read(errorFile)

    /** True when there's a crash report you haven't been told about yet. */
    fun hasUnseen(): Boolean = unseenFile?.exists() == true && crashFile?.exists() == true

    fun markSeen() {
        unseenFile?.delete()
    }

    /** Everything worth sending in one text: crash, last recovered error, recent trail, device. */
    fun fullReport(ctx: Context): String = buildString {
        append("Couch problem report\n")
        append("Couch ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE}) · Android ${Build.VERSION.SDK_INT} · ${Build.MANUFACTURER} ${Build.MODEL}\n")
        append(memoryLine(ctx)).append("\n\n")
        append("=== Last crash ===\n").append(crash() ?: "None recorded").append("\n\n")
        append("=== Last error Couch recovered from ===\n").append(lastError() ?: "None").append("\n\n")
        append("=== Smoothness while browsing (since Couch opened) ===\n").append(Smoothness.report()).append("\n")
        append("=== What Couch did recently ===\n").append(currentTrail().ifBlank { "(nothing yet)" }).append("\n")
    }

    fun clear() {
        crashFile?.delete()
        errorFile?.delete()
        unseenFile?.delete()
    }

    // ---------------------------------------------------------------- Android's exit records

    private fun checkExitReasons(app: Application) {
        if (Build.VERSION.SDK_INT < 30) return
        try {
            val am = app.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return
            val lastSeen = read(stateFile)?.trim()?.toLongOrNull() ?: 0L
            val exits = am.getHistoricalProcessExitReasons(app.packageName, 0, 5)
            exits.firstOrNull()?.let { write(stateFile, it.timestamp.toString()) }
            if (lastSeen == 0L) return // First run with this feature: don't report old history.
            // Newest first. Report the most recent unexpected exit we haven't reported yet.
            val bad = exits.firstOrNull { it.timestamp > lastSeen && isProblem(it) } ?: return
            // Java crashes already wrote a full report with the stack trace.
            if (bad.reason == ApplicationExitInfo.REASON_CRASH && (crashFile?.lastModified() ?: 0L) >= bad.timestamp - 60_000) return
            val text = buildString {
                append("${stamp.format(Date(bad.timestamp))} · Couch ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE}) · Android ${Build.VERSION.SDK_INT}\n")
                append("Android closed Couch: ${reasonName(bad.reason)}")
                if (bad.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE) append(" while it was on screen")
                append("\n")
                bad.description?.takeIf { it.isNotBlank() }?.let { append("Details: $it\n") }
                append("Memory at the time: ${bad.pss / 1024} MB (pss), ${bad.rss / 1024} MB (rss)\n")
                val trace = try {
                    bad.traceInputStream?.bufferedReader()?.use { r -> r.lineSequence().take(120).joinToString("\n") }
                } catch (e: Exception) {
                    null
                }
                if (!trace.isNullOrBlank()) append("\n--- Trace ---\n").append(trace).append("\n")
                append(trailSection(read(prevTrailFile) ?: ""))
            }
            writeCrash(text)
        } catch (e: Throwable) {
            // Reporting must never break startup.
        }
    }

    private fun isProblem(e: ApplicationExitInfo): Boolean {
        val onScreen = e.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE
        return when (e.reason) {
            ApplicationExitInfo.REASON_CRASH,
            ApplicationExitInfo.REASON_CRASH_NATIVE,
            ApplicationExitInfo.REASON_ANR,
            ApplicationExitInfo.REASON_INITIALIZATION_FAILURE,
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE,
            -> true
            // Being closed in the background (TV asleep, other apps) is normal; only report it on screen.
            ApplicationExitInfo.REASON_LOW_MEMORY,
            ApplicationExitInfo.REASON_SIGNALED,
            -> onScreen
            else -> false
        }
    }

    private fun reasonName(r: Int): String = when (r) {
        ApplicationExitInfo.REASON_CRASH -> "crash"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "native crash (usually the TV's video decoder or graphics driver)"
        ApplicationExitInfo.REASON_ANR -> "not responding (the screen froze)"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "the TV ran out of memory"
        ApplicationExitInfo.REASON_SIGNALED -> "killed by the system"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "used too many resources"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "failed to start"
        else -> "reason $r"
    }

    // ---------------------------------------------------------------- files

    private fun header(what: String) =
        "${stamp.format(Date())} · Couch ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE}) · Android ${Build.VERSION.SDK_INT}\n$what\n"

    private fun trailSection(t: String): String =
        if (t.isBlank()) "" else "\n--- What Couch was doing just before ---\n" + t.lines().takeLast(60).joinToString("\n") + "\n"

    private fun currentTrail(): String = synchronized(trail) { trail.joinToString("\n") }

    private fun writeCrash(text: String) {
        write(crashFile, text)
        try {
            unseenFile?.writeText("1")
        } catch (e: Exception) {
            // ignore
        }
    }

    private fun read(f: File?): String? = try {
        f?.takeIf { it.exists() }?.readText()
    } catch (e: Exception) {
        null
    }

    private fun write(f: File?, text: String) {
        try {
            f?.writeText(text)
        } catch (t: Throwable) {
            // Never let crash reporting cause a crash.
        }
    }
}
