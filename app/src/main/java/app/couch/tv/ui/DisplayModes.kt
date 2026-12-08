package app.couch.tv.ui

import android.app.Activity
import android.os.Build
import app.couch.tv.CrashLog
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Frame rate matching: switches the TV to a refresh rate that fits the video (24 Hz for films,
 * 50 Hz for European TV), so camera pans don't stutter. The screen may go black for a moment
 * while the TV switches, as with any app that does this.
 */
object DisplayModes {

    fun match(activity: Activity?, fps: Float) {
        if (activity == null || Build.VERSION.SDK_INT < 23 || fps < 10f) return
        try {
            @Suppress("DEPRECATION")
            val display = activity.windowManager.defaultDisplay
            val current = display.mode
            // Same resolution, a refresh rate that's a whole multiple of the video's; the highest such.
            val best = display.supportedModes
                .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
                .filter { m ->
                    val ratio = m.refreshRate / fps
                    val n = ratio.roundToInt()
                    n >= 1 && abs(ratio - n) < 0.012f
                }
                .maxByOrNull { it.refreshRate } ?: return
            if (best.modeId == current.modeId) return
            val w = activity.window
            val lp = w.attributes
            lp.preferredDisplayModeId = best.modeId
            w.attributes = lp
            CrashLog.note("Display set to ${best.refreshRate} Hz for $fps fps video")
        } catch (e: Exception) {
            CrashLog.note("Couldn't change the refresh rate: ${e.message}")
        }
    }

    /** Back to the TV's own choice when playback ends. */
    fun reset(activity: Activity?) {
        if (activity == null || Build.VERSION.SDK_INT < 23) return
        try {
            val w = activity.window
            val lp = w.attributes
            if (lp.preferredDisplayModeId != 0) {
                lp.preferredDisplayModeId = 0
                w.attributes = lp
            }
        } catch (e: Exception) {
            // ignore
        }
    }
}
