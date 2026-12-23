package com.saavdhan.app.system.watchdog

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.saavdhan.app.MainActivity
import com.saavdhan.app.R
import com.saavdhan.app.i18n.LocaleManager

/**
 * Always-on protection. It does no work of its own: it keeps our process alive, so that
 * [com.saavdhan.app.SaavdhanApplication] hears about every new app the moment it is installed. The
 * price is a permanent, silent notification, which Android requires. See ADR-0016.
 */
class GuardService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            }
            // Runs on every app open too, which moves the text to a newly chosen language.
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(LocaleManager.wrap(this)), type)
            running = true
        } catch (e: Exception) {
            // Android can refuse this while we are in the background. The periodic check still runs.
            Log.w("Saavdhan", "Always-on protection could not start", e)
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY // if the phone runs short of memory, bring us back
    }

    override fun onDestroy() {
        running = false
        super.onDestroy()
    }

    private fun notification(context: Context): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // Own category and lowest useful importance: no sound, and the user can hide it without
            // touching the "Threat alerts" category that carries the real warnings.
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.guard_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.guard_channel_desc)
                setShowBadge(false)
            }
            context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.guard_title))
            .setContentText(context.getString(R.string.guard_text))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setShowWhen(false)
            .setOngoing(true)
            .setContentIntent(open)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "saavdhan_guard"
        private const val NOTIFICATION_ID = 3 // 1 and 2 belong to ThreatNotifier

        /** True while the notification is up. Only touched on the main thread, read from anywhere. */
        @Volatile private var running = false

        /**
         * Safe to call often. Does nothing until the user has finished the welcome page, which is
         * where the permanent notification is explained.
         */
        fun ensureRunning(context: Context) {
            if (!LocaleManager.wasWelcomed(context)) return
            val intent = Intent(context, GuardService::class.java)
            try {
                // While the app is on screen a plain start is allowed. startForegroundService() gives
                // us only seconds to show the notification, and Android kills the app if a slow phone
                // is still busy drawing the first screen by then.
                context.startService(intent)
            } catch (e: IllegalStateException) {
                startFromBackground(context, intent)
            }
        }

        private fun startFromBackground(context: Context, intent: Intent) {
            if (running) return
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (e: IllegalStateException) {
                // Android 12+ blocks most starts from the background; the next app open retries.
                Log.i("Saavdhan", "Always-on protection must wait for the next app open")
            }
        }
    }
}
