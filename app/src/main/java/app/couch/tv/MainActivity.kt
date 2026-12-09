package app.couch.tv

import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import app.couch.tv.ui.CouchRoot
import app.couch.tv.ui.CouchTheme
import app.couch.tv.data.KeepAlive

class MainActivity : ComponentActivity() {

    private val app: CouchApp get() = application as CouchApp

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            CouchTheme {
                CouchRoot(app)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        app.inForeground = true
        CrashLog.note("Couch on screen")
        app.profiles.onScreen(if (app.lastStopAt == 0L) Long.MAX_VALUE else System.currentTimeMillis() - app.lastStopAt)
        // Use the API keys now and then so none of them lapse from disuse.
        KeepAlive.run(app)
        app.updater.checkIfDue()
        // TV just turned on: bring an old library up to date in the background, once you've settled in.
        app.refreshLibrarySoon()
        app.provider.check()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        app.lastInputAt = SystemClock.uptimeMillis()
        if (event.action == KeyEvent.ACTION_DOWN) {
            @Suppress("DEPRECATION")
            Smoothness.onInput(windowManager.defaultDisplay.refreshRate)
        }
        return try {
            super.dispatchKeyEvent(event)
        } catch (e: IllegalStateException) {
            // A known Compose focus bug ("Release should only be called once") shouldn't close
            // Couch: skip that one button press instead. Anything else still crashes and is reported.
            if (e.message?.contains("only be called once") != true) throw e
            CrashLog.note("Skipped a button press after a focus error")
            true
        }
    }

    override fun onResume() {
        super.onResume()
        app.updater.onResume()
    }

    override fun onStop() {
        Smoothness.summary()?.let { CrashLog.note(it) }
        super.onStop()
        app.inForeground = false
        app.lastStopAt = System.currentTimeMillis()
        CrashLog.note("Couch in the background")
        CrashLog.flush()
    }
}
