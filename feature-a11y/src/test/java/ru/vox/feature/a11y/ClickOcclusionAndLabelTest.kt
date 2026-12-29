package ru.vox.feature.a11y

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClickOcclusionAndLabelTest {

    @Test
    fun fabOccludesLastRowSwitch() {
        val nodes = XiaomiClockAlarmListFixture.nodes()
        val lastSwitch = nodes.filter { ToggleSetPolicy.isToggleLike(it) }
            .maxByOrNull { it.top ?: 0 }!!
        val refusal = ClickOcclusionPolicy.shouldRefuse(
            lastSwitch,
            nodes,
            screenBottom = XiaomiClockAlarmListFixture.SCREEN_H,
            screenTop = 0,
        )
        assertNotNull(refusal)
        assertTrue(
            refusal!!.reason == "fab_occlusion" || refusal.reason == "bottom_chrome",
        )
    }

    @Test
    fun midListSwitchNotRefused() {
        val nodes = XiaomiClockAlarmListFixture.nodes()
        val mid = ToggleSetPolicy.findToggleForTime(nodes, "13:30")!!
        val refusal = ClickOcclusionPolicy.shouldRefuse(
            mid,
            nodes,
            screenBottom = XiaomiClockAlarmListFixture.SCREEN_H,
            screenTop = 0,
        )
        assertNull(refusal)
    }

    @Test
    fun bottomTabRefused() {
        val nodes = XiaomiClockAlarmListFixture.nodes()
        val tab = nodes.first { it.text == "Будильник" && it.top != null && it.top!! > 2400 }
        val refusal = ClickOcclusionPolicy.shouldRefuse(
            tab,
            nodes,
            screenBottom = XiaomiClockAlarmListFixture.SCREEN_H,
            screenTop = 0,
        )
        assertNotNull(refusal)
        assertEquals("bottom_tab", refusal!!.reason)
    }

    @Test
    fun labelConsistentForEnable() {
        val nodes = XiaomiClockAlarmListFixture.nodes()
        val toggle = ToggleSetPolicy.findToggleForTime(nodes, "13:30")!!
        val label = ClickTargetLabelPolicy.overlayAndSpeechLabel(
            toggle,
            desiredChecked = true,
            localeRu = true,
        )
        assertTrue(label.contains("13:30"))
        assertTrue(label.contains("Включаю") || label.contains("13:30"))
        assertFalse(label.contains("Отключено"))
        assertEquals(
            label,
            ClickTargetLabelPolicy.overlayAndSpeechLabel(toggle, true, true),
        )
    }

    @Test
    fun labelPrefersRowTimeOverGeneric() {
        val nodes = XiaomiClockAlarmListFixture.nodes()
        val toggle = ToggleSetPolicy.findToggleForTime(nodes, "14:32")!!
        val human = ClickTargetLabelPolicy.humanLabel(toggle, desiredChecked = false)
        assertTrue(human.contains("14:32"))
        assertFalse(human.equals("Отключено", ignoreCase = true))
        assertFalse(human.equals("Будильник", ignoreCase = true))
    }
}
