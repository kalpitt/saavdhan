package com.saavdhan.app.system.watchdog

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.saavdhan.app.domain.protection.ProtectionHealth
import java.util.concurrent.TimeUnit

/**
 * Schedules the background [NewAppScanWorker]. Call [onAppOpen] when the app starts. Layers:
 *
 *  1. every ~15 minutes (the shortest interval Android allows);
 *  2. within seconds of any app being given Accessibility or notification access, which is the
 *     moment a scam app becomes able to steal ([SettingsTriggerJob]);
 *  3. right away for a new install, heard by [com.saavdhan.app.SaavdhanApplication] for as long as
 *     [GuardService] keeps our process alive.
 *
 * A phone's battery saver can still end 2 and 3. Layer 1 catches whatever they miss.
 */
object Watchdog {
    private const val PERIODIC_WORK = "saavdhan_periodic_new_app_scan"
    private const val ONESHOT_WORK = "saavdhan_oneshot_new_app_scan"

    /**
     * Ensures the background checks are scheduled, and runs one scan right now (so anything
     * installed since the app was last open is caught promptly).
     */
    fun onAppOpen(context: Context) {
        // Before the fresh check overwrites the evidence: did this phone let us run while closed?
        InstalledAppsSnapshot.setChecksStopped(
            context,
            ProtectionHealth.checksStopped(
                previously = InstalledAppsSnapshot.getChecksStopped(context),
                lastRunMillis = InstalledAppsSnapshot.getLastRunMillis(context),
                nowMillis = System.currentTimeMillis()
            )
        )

        val periodic = PeriodicWorkRequestBuilder<NewAppScanWorker>(15, TimeUnit.MINUTES).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC_WORK,
            ExistingPeriodicWorkPolicy.KEEP, // don't reset the schedule on every open
            periodic
        )
        SettingsTriggerJob.ensureScheduled(context)
        GuardService.ensureRunning(context)
        checkNow(context)
    }

    /** Runs one full check as soon as Android allows. */
    fun checkNow(context: Context) {
        val oneShot = OneTimeWorkRequestBuilder<NewAppScanWorker>().build()
        WorkManager.getInstance(context).enqueueUniqueWork(ONESHOT_WORK, ExistingWorkPolicy.REPLACE, oneShot)
    }
}
