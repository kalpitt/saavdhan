package com.saavdhan.app.system.watchdog

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.WorkerParameters

/**
 * Runs when some app was just given (or lost) Accessibility or notification access. It hands the
 * real work to [NewAppScanWorker] and renews the watch straight away, so the time in which a second
 * change could go unnoticed stays as short as possible.
 */
class SettingsTriggerWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        Watchdog.checkNow(applicationContext)
        // APPEND: the renewed watch starts once this run ends. REPLACE would cancel this very run.
        Watchdog.watchSettings(applicationContext, ExistingWorkPolicy.APPEND_OR_REPLACE)
        return Result.success()
    }
}
