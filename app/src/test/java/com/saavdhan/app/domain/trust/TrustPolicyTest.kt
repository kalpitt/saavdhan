package com.saavdhan.app.domain.trust

import com.saavdhan.app.domain.model.InstallSource
import com.saavdhan.app.domain.model.ScannedApp
import com.saavdhan.app.domain.risk.RiskEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** "I know this app" must quiet a false alarm without ever becoming a way to hide a real one. */
class TrustPolicyTest {

    private val passwordManager = ScannedApp(
        packageName = "com.example.passwords",
        label = "Passwords",
        installSource = InstallSource.PLAY_STORE,
        isSystemApp = false,
        hasAccessibilityEnabled = true,
        isDeviceAdmin = false,
        requestsSms = false,
        smsGranted = false,
        hasHiddenIcon = false,
        impersonatesSystemApp = false,
        firstInstallTimeMillis = 0L,
        signatureHashes = setOf("AA", "BB")
    )

    private fun assess(app: ScannedApp) = RiskEngine.assess(app)
    private val record = TrustPolicy.record(passwordManager, assess(passwordManager))
    private fun holds(app: ScannedApp) = TrustPolicy.holds(record, app, assess(app))

    @Test
    fun `a mild app can be trusted and stays trusted while unchanged`() {
        assertTrue(TrustPolicy.canTrust(assess(passwordManager)))
        assertTrue(holds(passwordManager))
    }

    @Test
    fun `a dangerous app can never be trusted, whatever the caller on the phone says`() {
        val dangerous = passwordManager.copy(installSource = InstallSource.SIDELOADED)
        assertFalse(TrustPolicy.canTrust(assess(dangerous)))
        assertFalse(holds(dangerous))
    }

    @Test
    fun `trust ends when the app gains a new power, even if it is still mild`() {
        val changed = passwordManager.copy(hasAccessibilityEnabled = false, hasNotificationListener = true)
        assertTrue(TrustPolicy.canTrust(assess(changed)))
        assertFalse(holds(changed))
    }

    @Test
    fun `trust ends when a copy signed by someone else takes its place`() {
        assertFalse(holds(passwordManager.copy(signatureHashes = setOf("CC"))))
    }

    @Test
    fun `no record means no trust`() {
        assertFalse(TrustPolicy.holds(null, passwordManager, assess(passwordManager)))
    }

    @Test
    fun `records survive being saved, and damaged ones are dropped`() {
        assertEquals(record, TrustPolicy.decode(TrustPolicy.encode(record)))
        listOf("", "com.a", "com.a|AA", "com.a|AA|NOT_A_SIGNAL", "|AA|ACCESSIBILITY").forEach {
            assertNull(it, TrustPolicy.decode(it))
        }
    }
}
