package com.saavdhan.app.domain.protection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtectionHealthTest {

    private val hour = 60 * 60_000L
    private val now = 1_000 * hour

    private fun issues(alerts: Boolean = true, battery: Boolean = true, stopped: Boolean = false, dismissed: Boolean = false) =
        ProtectionHealth.issues(alerts, battery, stopped, dismissed)

    @Test
    fun `nothing to fix when all is well`() {
        assertTrue(issues().isEmpty())
    }

    @Test
    fun `alerts being off always comes first`() {
        assertEquals(
            listOf(ProtectionIssue.ALERTS_OFF, ProtectionIssue.BATTERY_RESTRICTED),
            issues(alerts = false, battery = false)
        )
    }

    @Test
    fun `the battery card can be put away, but not once checks really stopped`() {
        assertTrue(issues(battery = false, dismissed = true).isEmpty())
        assertEquals(listOf(ProtectionIssue.CHECKS_STOPPED), issues(battery = false, dismissed = true, stopped = true))
    }

    @Test
    fun `a silent day means the phone stopped the checks`() {
        assertTrue(ProtectionHealth.checksStopped(false, now - 25 * hour, now))
        assertFalse(ProtectionHealth.checksStopped(true, now - 2 * hour, now))
    }

    @Test
    fun `reopening the app minutes later does not hide the problem`() {
        assertTrue(ProtectionHealth.checksStopped(true, now - 60_000, now))
    }

    @Test
    fun `never having run is not a failure`() {
        assertFalse(ProtectionHealth.checksStopped(false, 0L, now))
    }
}
