package app.couch.tv

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/**
 * "Open Couch when the TV turns on".
 *
 * Google TV has no setting to start an app at power on, so Couch does it itself:
 * - after a full restart, [BootReceiver] opens it;
 * - when the TV wakes from standby (the usual case), [WakeService] hears the screen
 *   turning on and opens it.
 * Android only lets an app bring itself to the front like this when it has the
 * "Display over other apps" permission, which the user grants once in the TV's settings.
 */
object AutoStart {

    fun enabled(ctx: Context): Boolean = (ctx.applicationContext as CouchApp).prefs.config.value.autoStart

    fun hasPermission(ctx: Context): Boolean = Settings.canDrawOverlays(ctx)

    /** Starts or stops the background helper to match the setting. Safe to call any time. */
    fun sync(ctx: Context) {
        val intent = Intent(ctx, WakeService::class.java)
        try {
            if (enabled(ctx)) ContextCompat.startForegroundService(ctx, intent) else ctx.stopService(intent)
        } catch (e: Exception) {
            // Android can refuse to start services from the background; we'll retry next time Couch opens.
        }
    }

    /** Opens the TV's "Display over other apps" screen for Couch. Returns false if this TV hides it. */
    fun openPermissionScreen(ctx: Context): Boolean {
        val attempts = listOf(
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")),
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION),
        )
        for (i in attempts) {
            try {
                ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return true
            } catch (e: Exception) {
                // try the next one
            }
        }
        return false
    }

    fun bringToFront(ctx: Context) {
        try {
            ctx.startActivity(
                Intent(ctx, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
            )
        } catch (e: Exception) {
            // Blocked without the permission; nothing else to do.
        }
    }
}

/** Opens Couch after the TV fully restarts. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (!AutoStart.enabled(ctx)) return
        AutoStart.sync(ctx)
        AutoStart.bringToFront(ctx)
    }
}

/** Small always-on helper that opens Couch whenever the screen turns on. */
class WakeService : Service() {

    private val handler = Handler(Looper.getMainLooper())

    private val screenOn = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            if (intent.action != Intent.ACTION_SCREEN_ON || !AutoStart.enabled(ctx)) return
            // Give Google TV a moment to finish waking up, then come to the front.
            handler.postDelayed({ AutoStart.bringToFront(this@WakeService) }, 1500)
        }
    }

    override fun onCreate() {
        super.onCreate()
        try {
            goForeground()
        } catch (e: Exception) {
            // Android sometimes refuses when it restarts us in the background. Opening Couch once starts us again.
            stopSelf()
            return
        }
        ContextCompat.registerReceiver(this, screenOn, IntentFilter(Intent.ACTION_SCREEN_ON), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!AutoStart.enabled(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        try {
            unregisterReceiver(screenOn)
        } catch (e: Exception) {
            // not registered
        }
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun goForeground() {
        val channelId = "couch-autostart"
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(NotificationChannel(channelId, "Open on power on", NotificationManager.IMPORTANCE_MIN))
        }
        val n = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Couch")
            .setContentText("Opens when the TV turns on")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, n)
        }
    }
}
