package com.saavdhan.app.data.trust

import android.content.Context
import com.saavdhan.app.data.scanner.AssessedApp
import com.saavdhan.app.domain.trust.TrustPolicy
import com.saavdhan.app.domain.trust.TrustRecord

/** Remembers, on this phone only, which mild apps the user said they know. Rules: [TrustPolicy]. */
class UserTrustStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("saavdhan_trust", Context.MODE_PRIVATE)

    private fun records(): List<TrustRecord> =
        prefs.getStringSet(KEY, null).orEmpty().mapNotNull { TrustPolicy.decode(it) }

    private fun save(records: List<TrustRecord>) {
        prefs.edit().putStringSet(KEY, records.mapTo(mutableSetOf()) { TrustPolicy.encode(it) }).apply()
    }

    /** The packages among [apps] whose trust still holds right now. */
    fun trusted(apps: List<AssessedApp>): Set<String> {
        val byPackage = records().associateBy { it.packageName }
        return apps.filter { TrustPolicy.holds(byPackage[it.app.packageName], it.app, it.assessment) }
            .mapTo(mutableSetOf()) { it.app.packageName }
    }

    fun trust(item: AssessedApp) {
        if (!TrustPolicy.canTrust(item.assessment)) return
        save(records().filter { it.packageName != item.app.packageName } + TrustPolicy.record(item.app, item.assessment))
    }

    fun forget(packageName: String) = save(records().filter { it.packageName != packageName })

    private companion object {
        const val KEY = "trusted_apps"
    }
}
