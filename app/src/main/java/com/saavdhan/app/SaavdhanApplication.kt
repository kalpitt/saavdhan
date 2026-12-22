package com.saavdhan.app

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import com.saavdhan.app.system.watchdog.Watchdog

/**
 * Listens for new installs for as long as our process is alive, which on most phones is a good
 * while after the app was last open or a background check last ran. It is a bonus on top of the
 * periodic check, never a replacement: once Android ends the process, the listener goes with it.
 */
class SaavdhanApplication : Application() {

    private val installs = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            Watchdog.checkNow(context.applicationContext)
        }
    }

    override fun onCreate() {
        super.onCreate()
        // Updates arrive as PACKAGE_ADDED too. Good: an update can turn a harmless app bad.
        val filter = IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply { addDataScheme("package") }
        ContextCompat.registerReceiver(this, installs, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }
}
