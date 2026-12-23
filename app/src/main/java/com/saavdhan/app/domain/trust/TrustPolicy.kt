package com.saavdhan.app.domain.trust

import com.saavdhan.app.domain.model.RiskAssessment
import com.saavdhan.app.domain.model.RiskLevel
import com.saavdhan.app.domain.model.RiskSignal
import com.saavdhan.app.domain.model.ScannedApp

/** What the user vouched for: this app, signed by this maker, showing exactly these signs. */
data class TrustRecord(
    val packageName: String,
    val signatures: Set<String>,
    val signals: Set<RiskSignal>
)

/**
 * Rules for "I know this app", the user's way to silence a false alarm.
 *
 * Deliberately narrow, because a scammer on the phone may tell the victim to tap it:
 *  - it is only offered for the mild "Worth checking" level, never for dangerous apps;
 *  - it ends by itself if the app gains a new warning sign, gets more dangerous, or is replaced by
 *    a copy signed by someone else.
 *
 * Pure logic, no Android (TrustPolicyTest). See ADR-0015.
 */
object TrustPolicy {

    fun canTrust(assessment: RiskAssessment): Boolean =
        assessment.level == RiskLevel.SUSPICIOUS && !assessment.allowlisted

    fun record(app: ScannedApp, assessment: RiskAssessment): TrustRecord =
        TrustRecord(app.packageName, app.signatureHashes, assessment.signals.toSet())

    fun holds(record: TrustRecord?, app: ScannedApp, assessment: RiskAssessment): Boolean {
        if (record == null || record.packageName != app.packageName) return false
        if (!canTrust(assessment)) return false
        if (record.signatures != app.signatureHashes) return false
        return (assessment.signals.toSet() - record.signals).isEmpty()
    }

    // Stored as "package|SIG,SIG|SIGNAL,SIGNAL". None of the parts can contain '|' or ','.

    fun encode(record: TrustRecord): String =
        listOf(
            record.packageName,
            record.signatures.sorted().joinToString(","),
            record.signals.map { it.name }.sorted().joinToString(",")
        ).joinToString("|")

    /** Null for anything unreadable, so a damaged entry means "not trusted". */
    fun decode(entry: String): TrustRecord? {
        val parts = entry.split('|')
        if (parts.size != 3 || parts[0].isEmpty()) return null
        fun list(s: String) = s.split(',').filter { it.isNotEmpty() }
        val signals = list(parts[2]).map { name -> RiskSignal.entries.firstOrNull { it.name == name } ?: return null }
        return TrustRecord(parts[0], list(parts[1]).toSet(), signals.toSet())
    }
}
