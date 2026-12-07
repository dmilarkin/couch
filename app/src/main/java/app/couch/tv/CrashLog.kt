package app.couch.tv

import android.app.Application
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Keeps the last crash (and the last error we recovered from) in a small text file,
 * so it can be read from the phone remote's Settings and sent for fixing.
 */
object CrashLog {
    private var crashFile: File? = null
    private var errorFile: File? = null

    fun install(app: Application) {
        crashFile = File(app.filesDir, "last-crash.txt")
        errorFile = File(app.filesDir, "last-error.txt")
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            write(crashFile, e)
            previous?.uncaughtException(thread, e)
        }
    }

    /** An error the app caught and survived (e.g. the provider timing out). */
    fun note(e: Throwable) = write(errorFile, e)

    fun crash(): String? = read(crashFile)
    fun lastError(): String? = read(errorFile)

    fun clear() {
        crashFile?.delete()
        errorFile?.delete()
    }

    private fun read(f: File?): String? = try {
        f?.takeIf { it.exists() }?.readText()
    } catch (e: Exception) {
        null
    }

    private fun write(f: File?, e: Throwable) {
        try {
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            f?.writeText("$stamp · Couch ${BuildConfig.VERSION_NAME} · Android ${android.os.Build.VERSION.SDK_INT}\n${e.stackTraceToString()}")
        } catch (t: Throwable) {
            // Never let crash reporting cause a crash.
        }
    }
}
