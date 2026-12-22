package com.saavdhan.app.system.watchdog

import android.content.Context
import com.saavdhan.app.domain.model.RiskLevel

/**
 * Remembers which packages we'd already seen AND the risk level each had, so the watchdog can
 * spot newly-installed dangerous apps and apps that escalated (gained dangerous powers) since
 * the last check. Stored locally in SharedPreferences.
 *
 * Format v2: entries are "package:LEVEL". v1 entries (bare package names) decode with a null
 * level, which [WatchdogPolicy] treats as "baseline silently" — so upgrading never spams alerts.
 */
object InstalledAppsSnapshot {
    private const val PREFS = "saavdhan_watchdog"
    private const val KEY_PACKAGES = "known_packages"
    private const val KEY_LAST_RUN = "last_run_millis"
    private const val KEY_CHECKS_STOPPED = "checks_stopped"
    private const val KEY_BATTERY_CARD_DISMISSED = "battery_card_dismissed"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** True if the phone went a full day without letting the background check run. */
    fun getChecksStopped(context: Context): Boolean = prefs(context).getBoolean(KEY_CHECKS_STOPPED, false)

    fun setChecksStopped(context: Context, stopped: Boolean) {
        prefs(context).edit().putBoolean(KEY_CHECKS_STOPPED, stopped).apply()
    }

    /** True once the user tapped "Later" on the home screen's battery card. */
    fun isBatteryCardDismissed(context: Context): Boolean = prefs(context).getBoolean(KEY_BATTERY_CARD_DISMISSED, false)

    fun dismissBatteryCard(context: Context) {
        prefs(context).edit().putBoolean(KEY_BATTERY_CARD_DISMISSED, true).apply()
    }

    /** Known package → last-seen risk level (null level = migrated v1 entry). Null map = first run. */
    fun getLevels(context: Context): Map<String, RiskLevel?>? =
        WatchdogPolicy.decode(
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getStringSet(KEY_PACKAGES, null)
        )

    fun saveLevels(context: Context, levels: Map<String, RiskLevel?>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(KEY_PACKAGES, WatchdogPolicy.encode(levels))
            .apply()
    }

    /** An app was removed. If it ever comes back, it counts as newly installed. */
    fun forget(context: Context, packageName: String) {
        val levels = getLevels(context) ?: return
        if (packageName in levels) saveLevels(context, levels - packageName)
    }

    /** When the watchdog last completed a scan, in epoch milliseconds. Returns 0 if never run. */
    fun getLastRunMillis(context: Context): Long =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_RUN, 0L)

    fun setLastRunMillis(context: Context, millis: Long) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_RUN, millis)
            .apply()
    }
}
