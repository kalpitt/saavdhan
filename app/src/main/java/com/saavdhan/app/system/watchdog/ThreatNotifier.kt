package com.saavdhan.app.system.watchdog

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.saavdhan.app.MainActivity
import com.saavdhan.app.R
import com.saavdhan.app.data.scanner.AssessedApp
import com.saavdhan.app.i18n.LocaleManager
import com.saavdhan.app.system.deeplink.SettingsDeepLinks

/** Builds and posts the "a new app looks dangerous" notification. */
object ThreatNotifier {

    private const val CHANNEL_ID = "saavdhan_threats"
    private const val THREAT_ID = 1 // one per app: the package name is the notification's tag
    private const val TEST_ID = 2

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        // Creating it again is harmless, and keeps its name in the user's current language.
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.watchdog_channel_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.watchdog_channel_desc)
        }
        manager.createNotificationChannel(channel)
    }

    /**
     * Would a warning actually reach the user? Covers the Android 13+ permission, the app's
     * notifications being switched off, and only our "Threat alerts" category being switched off.
     */
    fun alertsAllowed(context: Context): Boolean {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true
        val channel = manager.getNotificationChannel(CHANNEL_ID) ?: return true // not created yet
        return channel.importance != NotificationManager.IMPORTANCE_NONE
    }

    /** The system page where our notifications can be switched on, best screen first. */
    fun settingsIntents(context: Context): List<Intent> = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            add(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
        add(SettingsDeepLinks.appInfo(context.packageName))
    }

    /**
     * Warn about a dangerous app. Returns false if the warning could not be shown, so the caller
     * can remember to try again. Tapping it opens that app's page, not the home screen.
     */
    fun notifyThreat(baseContext: Context, assessed: AssessedApp, escalation: Boolean = false): Boolean {
        // Background code gets the phone's language; warn in the language the user picked.
        val context = LocaleManager.wrap(baseContext)
        val titleRes = if (escalation) R.string.watchdog_escalation_title else R.string.watchdog_title
        val textRes = if (escalation) R.string.watchdog_escalation_text else R.string.watchdog_text
        val packageName = assessed.app.packageName
        return post(
            context = context,
            tag = packageName,
            id = THREAT_ID,
            title = context.getString(titleRes),
            text = context.getString(textRes, assessed.app.label),
            open = MainActivity.openAppIntent(context, packageName)
        )
    }

    /** A harmless sample, so a family member can check that warnings really arrive on this phone. */
    fun notifyTest(baseContext: Context): Boolean {
        val context = LocaleManager.wrap(baseContext)
        return post(
            context = context,
            tag = null,
            id = TEST_ID,
            title = context.getString(R.string.test_alert_title),
            text = context.getString(R.string.test_alert_text),
            open = Intent(context, MainActivity::class.java)
        )
    }

    /** Take down the warning about one app that has just been removed. */
    fun clear(context: Context, packageName: String) =
        NotificationManagerCompat.from(context).cancel(packageName, THREAT_ID)

    /** Take down warnings about apps that are gone or no longer dangerous. */
    fun clearResolved(context: Context, stillDangerous: Set<String>) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val shown = try {
            manager.activeNotifications
        } catch (e: Exception) {
            return // some phones throw here; a leftover warning is harmless
        }
        shown.filter { it.id == THREAT_ID && it.tag != null && it.tag !in stillDangerous }
            .forEach { manager.cancel(it.tag, it.id) }
    }

    /** [alertsAllowed] checks the permission first; lint can't see through the helper method. */
    @SuppressLint("MissingPermission")
    private fun post(context: Context, tag: String?, id: Int, title: String, text: String, open: Intent): Boolean {
        ensureChannel(context)
        if (!alertsAllowed(context)) return false
        val pending = PendingIntent.getActivity(
            context,
            tag.hashCode(),
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            // Without this Android cuts the text to one line and hides "do not share any OTP".
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        return try {
            NotificationManagerCompat.from(context).notify(tag, id, notification)
            true
        } catch (e: SecurityException) {
            false
        }
    }
}
