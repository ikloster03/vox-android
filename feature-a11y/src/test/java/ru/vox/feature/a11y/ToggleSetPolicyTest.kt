package ru.vox.feature.a11y

import kotlinx.coroutines.runBlocking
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
        assertEquals("time:14:32|однократно", ToggleSetPolicy.rowIdentity(toggle))
    }

    @Test
    fun isToggleAction() {
        assertTrue(ToggleSetPolicy.isToggleAction("set_toggle"))
        assertTrue(ToggleSetPolicy.isToggleAction("ensure_checked"))
        assertFalse(ToggleSetPolicy.isToggleAction("click"))
        assertNull(ToggleSetPolicy.normalizeTime("nope"))
        assertEquals("13:30", ToggleSetPolicy.normalizeTime("13:30"))
    }

    private fun run(
        start: Boolean,
        desired: Boolean,
        flips: Boolean = true,
        guard: ToggleFlapGuard = ToggleFlapGuard(),
    ): Pair<ToggleSetPolicy.Result, Int> = runBlocking {
        var nodes = XiaomiClockAlarmListFixture.nodes().map {
            if (it.row?.startsWith("13:30") == true) it.copy(checked = start) else it
        }
        val target = ToggleSetPolicy.findToggleForTime(nodes, "13:30")!!
        var clicks = 0
        val result = ToggleSetPolicy.execute(
            target = target,
            desired = desired,
            guard = guard,
            read = { nodes },
            click = { n ->
                clicks++
                if (flips) nodes = nodes.map { if (it.id == n.id) it.copy(checked = !it.checked!!) else it }
                true
            },
            settle = {},
        )
        result to clicks
    }

    @Test
    fun executeAlreadyOnDoesNotClick() {
        val (result, clicks) = run(start = true, desired = true)
        assertEquals(0, clicks)
        assertTrue(result.verified)
    }

    @Test
    fun executeOffClicksOnceAndVerifies() {
        val (result, clicks) = run(start = false, desired = true)
        assertEquals(1, clicks)
        assertEquals(true, result.after)
        assertTrue(result.verified)
    }

    @Test
    fun executeUnchangedIsNotVerified() {
        val (result, clicks) = run(start = false, desired = true, flips = false)
        assertEquals(1, clicks)
        assertFalse(result.verified)
    }

    @Test
    fun executeBlockedByFlapGuard() {
        val guard = ToggleFlapGuard()
        val key = ToggleSetPolicy.rowIdentity(
            ToggleSetPolicy.findToggleForTime(XiaomiClockAlarmListFixture.nodes(), "13:30"),
        )!!
        guard.tryRecordFlip(key)
        guard.tryRecordFlip(key)
        val (result, clicks) = run(start = false, desired = true, guard = guard)
        assertEquals(0, clicks)
        assertTrue(result.blocked)
        assertEquals(false, result.after)
    }

    @Test
    fun unknownStateDoesNotClick() {
        assertFalse(ToggleSetPolicy.decide(null, true).shouldClick)
    }

    @Test
    fun stateDescriptionAbbreviations() {
        assertEquals(true, ToggleSetPolicy.inferCheckedFromLabels(listOf("Вкл.")))
        assertEquals(false, ToggleSetPolicy.inferCheckedFromLabels(listOf("Откл.")))
    }

    @Test
    fun resolveTargetMapsTimeLabelToItsSwitch() {
        val nodes = XiaomiClockAlarmListFixture.nodes()
        val label = nodes.first { it.text == "13:30" }
        val target = ToggleSetPolicy.resolveTarget(nodes, label.id, null, null, null).node
        assertTrue(target!!.row!!.startsWith("13:30"))
    }

    @Test
    fun resolveTargetRefusesTabAndAmbiguousTime() {
        val nodes = XiaomiClockAlarmListFixture.nodes()
        val tab = nodes.first { it.text == "Будильник" }
        assertNull(ToggleSetPolicy.resolveTarget(nodes, tab.id, null, null, null).node)
        assertNull(ToggleSetPolicy.resolveTarget(nodes, null, null, "14:00", null).node)
        assertNull(ToggleSetPolicy.findToggleForTime(nodes, "13:30", "нет такого"))
    }

    @Test
    fun rematchIgnoresShiftedIds() {
        val nodes = XiaomiClockAlarmListFixture.nodes()
        val target = ToggleSetPolicy.findToggleForTime(nodes, "13:30")!!
        val shifted = nodes.map { it.copy(id = it.id + 1) }
        assertTrue(ToggleSetPolicy.rematch(target, shifted)!!.row!!.startsWith("13:30"))
    }
}
