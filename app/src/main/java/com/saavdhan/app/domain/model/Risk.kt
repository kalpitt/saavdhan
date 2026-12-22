package com.saavdhan.app.domain.model

/**
 * How worried should the user be about a given app? Ordered from calmest to most alarming.
 * `ordinal` (the position in this list) doubles as a sort key so the UI can show the scariest first.
 */
enum class RiskLevel {
    /** Nothing concerning found. */
    LOW,

    /** One mild clue. Probably fine, but worth a glance. */
    SUSPICIOUS,

    /** A combination that scam apps commonly show. Treat seriously. */
    HIGH,

    /** The classic spyware fingerprint. Almost certainly malicious. Act now. */
    CRITICAL
}

/**
 * One specific reason an app looked risky. Each value is just an identifier — the actual words
 * shown to the user (in Hindi or English) live in the string resources, looked up in the UI layer.
 * This keeps the danger rules testable without dragging in Android.
 */
enum class RiskSignal {
    /** Holds an Accessibility Service — can read the screen and tap on the user's behalf. */
    ACCESSIBILITY,

    /** Is a Device Admin — gains powers that block uninstall. */
    DEVICE_ADMIN,

    /** Can read/receive SMS — where bank OTPs arrive. */
    SMS_ACCESS,

    /**
     * A SIDELOADED app that can read SMS. The plainest scam app of all needs nothing else: it
     * quietly forwards bank OTPs. Replaces [SMS_ACCESS] (never both), which stays mild because
     * plenty of store apps read SMS for good reasons.
     */
    SMS_ACCESS_SIDELOADED,

    /** Sideloaded app that requests SMS (but not yet granted). Often paired with other red flags. */
    SMS_REQUESTED,

    /** Holds Notification Listener Service — can read every notification, including bank OTPs. */
    NOTIFICATION_LISTENER,

    /** Was sideloaded (installed from an APK, not a store). */
    SIDELOADED,

    /** Hides its icon from the launcher (sideloaded apps only; store-installed helpers may lack icons legitimately). */
    HIDDEN_ICON,

    /** Pretends to be a trusted system app. */
    IMPERSONATION,

    /** Was installed very recently (e.g., within the last 24 hours). */
    NEW_INSTALL,

    /** Was sideloaded directly from a common messenger (WhatsApp, Telegram). Extremely high risk for trojans. */
    SIDELOADED_VIA_MESSENGER,

    /**
     * Sideloaded app named like a scam bait file — "Wedding Invitation", "E-Challan", "Bill Update".
     * Real invitations, bills, and parcel notices are documents, never apps; an app wearing a
     * document's name IS the disguise (the 2026 India campaign fingerprint).
     */
    LURE_LABEL,

    /**
     * Sideloaded app that asks for the power to install OTHER apps (REQUEST_INSTALL_PACKAGES).
     * The two-stage dropper tell: a harmless-looking first app sneaks in the real spyware.
     */
    INSTALL_PACKAGES_REQUESTED,

    /**
     * Sideloaded app whose manifest DECLARES an Accessibility Service that isn't switched on yet.
     * The early warning before the victim taps "Allow" — once enabled, [ACCESSIBILITY] takes over.
     */
    ACCESSIBILITY_DECLARED
}

/** Signals that mean the app can ALREADY do harm, as opposed to merely looking like a scam. */
private val ACTIVE_POWERS = setOf(
    RiskSignal.ACCESSIBILITY,
    RiskSignal.DEVICE_ADMIN,
    RiskSignal.SMS_ACCESS,
    RiskSignal.SMS_ACCESS_SIDELOADED,
    RiskSignal.NOTIFICATION_LISTENER
)

/**
 * The verdict for one app: its [level], its risk [score], the [signals] that explain why, and whether we chose to
 * trust it via the allowlist (so the UI can say "we recognise this app").
 */
data class RiskAssessment(
    val level: RiskLevel,
    val score: Int,
    val signals: List<RiskSignal>,
    val allowlisted: Boolean
) {
    /** False for a scam app caught before the user granted it anything: still time to stop it. */
    val hasActivePowers: Boolean get() = signals.any { it in ACTIVE_POWERS }
}
