package com.saavdhan.app

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import com.saavdhan.app.system.watchdog.InstalledAppsSnapshot
import com.saavdhan.app.system.watchdog.ThreatNotifier
import com.saavdhan.app.system.watchdog.Watchdog

/**
 * Listens for apps being installed or removed for as long as our process is alive, which is what
 * [com.saavdhan.app.system.watchdog.GuardService] is for. If the phone ends the process anyway, the
 * listener goes with it and the periodic check takes over.
 */
class SaavdhanApplication : Application() {

    private val appChanges = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val app = context.applicationContext
            if (intent.action == Intent.ACTION_PACKAGE_FULLY_REMOVED) {
                val packageName = intent.data?.schemeSpecificPart ?: return
                // Forget it, or the same scam app installed again a minute later would count as
                // "already warned about" and stay silent.
                InstalledAppsSnapshot.forget(app, packageName)
                ThreatNotifier.clear(app, packageName)
            }
            Watchdog.checkNow(app)
        }
    }

    override fun onCreate() {
        super.onCreate()
        // Updates arrive as PACKAGE_ADDED too. Good: an update can turn a harmless app bad.
        val filter = IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply {
            addAction(Intent.ACTION_PACKAGE_FULLY_REMOVED) // not sent for updates
            addDataScheme("package")
        }
        ContextCompat.registerReceiver(this, appChanges, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }
}
