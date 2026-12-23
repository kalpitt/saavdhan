package com.saavdhan.app.system.watchdog

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Brings always-on protection back after a reboot or an update of Saavdhan itself. */
class GuardRestartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        GuardService.ensureRunning(context)
        SettingsTriggerJob.ensureScheduled(context) // Android forgets it at reboot
        Watchdog.checkNow(context) // anything installed while we were down
    }
}
