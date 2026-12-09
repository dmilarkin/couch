package app.couch.tv

import android.os.SystemClock
import android.view.Choreographer

/**
 * Measures how smooth browsing is, for the problem report: while buttons are being pressed it
 * times every screen refresh and counts the slow ones and the freezes, per screen. Nothing is
 * measured while the remote is untouched or a video is playing.
 */
object Smoothness {

    private class Stats {
        var frames = 0
        var slow = 0
        var freezes = 0
        var worstMs = 0L
    }

    /** The screen being shown ("Home", "Movies", "Movie page"…), set by the app as you move around. */
    @Volatile
    var screen: String = "Home"

    private val stats = LinkedHashMap<String, Stats>()
    private var running = false
    private var lastFrame = 0L
    private var lastInput = 0L
    private var frameMs = 1000.0 / 60

    private val callback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            val now = SystemClock.uptimeMillis()
            if (lastFrame != 0L && screen != "Player") {
                val ms = (frameTimeNanos - lastFrame) / 1_000_000
                val s = synchronized(stats) { stats.getOrPut(screen) { Stats() } }
                s.frames++
                if (ms > frameMs * 1.6) s.slow++
                if (ms > s.worstMs) s.worstMs = ms
                if (ms >= 700) {
                    s.freezes++
                    CrashLog.note("Freeze: ${"%.1f".format(ms / 1000.0)} s on $screen")
                }
            }
            lastFrame = frameTimeNanos
            if (now - lastInput < 1_500) {
                Choreographer.getInstance().postFrameCallback(this)
            } else {
                running = false
                lastFrame = 0L
            }
        }
    }

    /** Called for every remote button press (on the main thread). */
    fun onInput(refreshRate: Float) {
        lastInput = SystemClock.uptimeMillis()
        if (refreshRate > 20f) frameMs = 1000.0 / refreshRate
        if (!running) {
            running = true
            lastFrame = 0L
            Choreographer.getInstance().postFrameCallback(callback)
        }
    }

    /** A few lines for the problem report. */
    fun report(): String = synchronized(stats) {
        if (stats.isEmpty()) return "Nothing measured yet. Browse around for a minute, then open the report again."
        buildString {
            stats.entries.sortedByDescending { it.value.frames }.forEach { (name, s) ->
                if (s.frames < 30) return@forEach
                val pct = 100.0 * s.slow / s.frames
                val verdict = when {
                    s.freezes > 0 || pct >= 15 -> "stutters"
                    pct >= 5 -> "a little uneven"
                    else -> "smooth"
                }
                append("$name: $verdict · ${"%.1f".format(pct)}% slow frames of ${"%,d".format(s.frames)}")
                if (s.freezes > 0) append(" · ${s.freezes} freeze" + if (s.freezes == 1) "" else "s")
                append(" · slowest ${s.worstMs} ms\n")
            }
        }.ifBlank { "Not enough browsing measured yet." }
    }

    /** One line for the activity trail when Couch goes to the background. */
    fun summary(): String? = synchronized(stats) {
        val parts = stats.entries.filter { it.value.frames >= 30 }.map { (name, s) ->
            "$name ${"%.0f".format(100.0 * s.slow / s.frames)}% slow" + if (s.freezes > 0) ", ${s.freezes} freezes" else ""
        }
        if (parts.isEmpty()) null else "Smoothness: " + parts.joinToString("; ")
    }
}
