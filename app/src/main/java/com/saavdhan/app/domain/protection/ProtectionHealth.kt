package com.saavdhan.app.domain.protection

/** Something that would stop a danger warning from reaching the user. Most serious first. */
enum class ProtectionIssue {
    /** Notifications are off, so we could spot a scam app and have no way to say so. */
    ALERTS_OFF,

    /** The phone went a whole day without letting our background check run. */
    CHECKS_STOPPED,

    /** Battery saving may pause the background check. */
    BATTERY_RESTRICTED
}

/** Decides which protection problem to show. Pure logic, no Android (ProtectionHealthTest). */
object ProtectionHealth {
    private const val HOUR_MS = 60 * 60_000L

    /** The check runs about every 15 minutes, so a full silent day means the phone stopped it. */
    const val STOPPED_AFTER_MS = 24 * HOUR_MS

    fun issues(
        alertsAllowed: Boolean,
        batteryExempt: Boolean,
        checksStopped: Boolean,
        batteryCardDismissed: Boolean
    ): List<ProtectionIssue> = buildList {
        if (!alertsAllowed) add(ProtectionIssue.ALERTS_OFF)
        when {
            checksStopped -> add(ProtectionIssue.CHECKS_STOPPED)
            !batteryExempt && !batteryCardDismissed -> add(ProtectionIssue.BATTERY_RESTRICTED)
        }
    }

    /**
     * Called when the app opens, before the open itself triggers a fresh check. A gap of under an
     * hour proves nothing (the last check may be from the previous open), so it changes nothing.
     */
    fun checksStopped(previously: Boolean, lastRunMillis: Long, nowMillis: Long): Boolean {
        if (lastRunMillis <= 0L) return previously
        val gap = nowMillis - lastRunMillis
        return when {
            gap >= STOPPED_AFTER_MS -> true
            gap >= HOUR_MS -> false
            else -> previously
        }
    }
}
