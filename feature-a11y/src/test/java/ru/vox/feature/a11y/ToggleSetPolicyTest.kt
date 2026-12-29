package ru.vox.feature.a11y

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ToggleSetPolicyTest {

    @Test
    fun alreadyOn_noClick() {
        val decision = ToggleSetPolicy.decide(before = true, desired = true)
        assertFalse(decision.shouldClick)
        val verified = ToggleSetPolicy.verify(
            before = true,
            after = true,
            desired = true,
            clicked = false,
        )
        assertTrue(verified.verified)
        assertFalse(verified.clicked)
    }

    @Test
    fun offThenEnable_verified() {
        val decision = ToggleSetPolicy.decide(before = false, desired = true)
        assertTrue(decision.shouldClick)
        val verified = ToggleSetPolicy.verify(
            before = false,
            after = true,
            desired = true,
            clicked = true,
        )
        assertTrue(verified.verified)
        assertTrue(verified.clicked)
        assertEquals(false, verified.before)
        assertEquals(true, verified.after)
        assertEquals(true, verified.desired)
    }

    @Test
    fun clickDoesNotChange_verifiedFalse() {
        val verified = ToggleSetPolicy.verify(
            before = false,
            after = false,
            desired = true,
            clicked = true,
        )
        assertFalse(verified.verified)
        assertTrue(verified.message.contains("не совпало") || verified.message.contains("выкл"))
    }

    @Test
    fun findToggleForTime_xiaomiFixture() {
        val nodes = XiaomiClockAlarmListFixture.nodes()
        val toggle = ToggleSetPolicy.findToggleForTime(nodes, "13:30")
        assertNotNull(toggle)
        assertEquals(false, toggle!!.checked)
        assertTrue(toggle.row!!.contains("13:30"))
        val on = ToggleSetPolicy.findToggleForTime(nodes, "12:00")
        assertEquals(true, on!!.checked)
    }

    @Test
    fun findToggleDisambiguatesSubtitle() {
        val nodes = XiaomiClockAlarmListFixture.nodes()
        val ai = ToggleSetPolicy.findToggleForTime(nodes, "14:00", "AI мит")
        assertNotNull(ai)
        assertTrue(ai!!.row!!.contains("AI мит"))
        val once = ToggleSetPolicy.findToggleForTime(nodes, "14:00", "Однократно")
        assertTrue(once!!.row!!.contains("Однократно"))
        assertTrue(ai.id != once.id)
    }

    @Test
    fun rowIdentityUsesTime() {
        val nodes = XiaomiClockAlarmListFixture.nodes()
        val toggle = ToggleSetPolicy.findToggleForTime(nodes, "14:32")!!
        assertEquals("time:14:32", ToggleSetPolicy.rowIdentity(toggle))
    }

    @Test
    fun isToggleAction() {
        assertTrue(ToggleSetPolicy.isToggleAction("set_toggle"))
        assertTrue(ToggleSetPolicy.isToggleAction("ensure_checked"))
        assertFalse(ToggleSetPolicy.isToggleAction("click"))
        assertNull(ToggleSetPolicy.normalizeTime("nope"))
        assertEquals("13:30", ToggleSetPolicy.normalizeTime("13:30"))
    }
}
