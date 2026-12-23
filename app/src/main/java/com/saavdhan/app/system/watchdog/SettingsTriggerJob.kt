package com.saavdhan.app.system.watchdog

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.provider.Settings

/**
 * Android wakes this within seconds of any app being given (or losing) Accessibility or notification
 * access, the moment a scam app becomes able to steal. It hands the real work to [NewAppScanWorker].
 *
 * Why not WorkManager, like everything else here: when the wake-up has to start our process,
 * WorkManager re-schedules its jobs during start-up and cancels the one that was just triggered, so
 * the change is lost. Seen on an Android 8 emulator with the app killed. See ADR-0007.
 */
class SettingsTriggerJob : JobService() {

    override fun onStartJob(params: JobParameters): Boolean {
        Watchdog.checkNow(applicationContext)
        // A trigger fires once. Renewing it before this run ends means no change slips in between.
        schedule(applicationContext)
        return false // nothing left running here
    }

    override fun onStopJob(params: JobParameters): Boolean = false

    companion object {
        // WorkManager numbers its jobs from 0 up, so a negative id can never collide with them.
        private const val JOB_ID = -1

        /**
         * Start watching, unless we already are. Android forgets this at reboot; the periodic check
         * calls it again.
         */
        fun ensureScheduled(context: Context) {
            val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
            if (scheduler.getPendingJob(JOB_ID) == null) schedule(context)
        }

        private fun schedule(context: Context) {
            val job = JobInfo.Builder(JOB_ID, ComponentName(context, SettingsTriggerJob::class.java))
            listOf(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, "enabled_notification_listeners").forEach {
                job.addTriggerContentUri(JobInfo.TriggerContentUri(Settings.Secure.getUriFor(it), 0))
            }
            job.setTriggerContentUpdateDelay(1_000L).setTriggerContentMaxDelay(5_000L)
            (context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler).schedule(job.build())
        }
    }
}
