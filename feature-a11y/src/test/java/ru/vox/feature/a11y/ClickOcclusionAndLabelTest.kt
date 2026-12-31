package ru.vox.feature.a11y

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClickOcclusionAndLabelTest {

    private val nodes = XiaomiClockAlarmListFixture.nodes()

    @Test
    fun fabOccludesLastRowSwitch() {
        val lastSwitch = nodes.filter { ToggleSetPolicy.isToggleLike(it) }.maxByOrNull { it.top ?: 0 }!!
        val refusal = ClickOcclusionPolicy.shouldRefuse(lastSwitch, nodes)
        assertNotNull(refusal)
        assertEquals("fab_occlusion", refusal!!.reason)
    }

    @Test
    fun midListSwitchNotRefused() {
        val mid = ToggleSetPolicy.findToggleForTime(nodes, "13:30")!!
        assertNull(ClickOcclusionPolicy.shouldRefuse(mid, nodes))
    }

    @Test
    fun switchUnderTabBarRefused() {
        val mid = ToggleSetPolicy.findToggleForTime(nodes, "13:30")!!
        val under = mid.copy(top = 2504, bottom = 2603)
        val refusal = ClickOcclusionPolicy.shouldRefuse(under, nodes)
        assertEquals("tab_occlusion", refusal?.reason)
    }

    @Test
    fun intentionalTabClickAllowed() {
        val tab = nodes.first { it.text == "Таймер" }
        assertNull(ClickOcclusionPolicy.shouldRefuse(tab, nodes))
        assertFalse(ToggleSetPolicy.isToggleLike(tab))
    }

    @Test
    fun higherWindowAndInvisibleSwitchRefused() {
        val mid = ToggleSetPolicy.findToggleForTime(nodes, "13:30")!!
        val window = ClickOcclusionPolicy.Bounds(900, 600, 1220, 900)
        assertEquals("window_occlusion", ClickOcclusionPolicy.shouldRefuse(mid, nodes, listOf(window))?.reason)
        assertEquals("not_visible", ClickOcclusionPolicy.shouldRefuse(mid, nodes, visibleToUser = false)?.reason)
    }

    @Test
    fun selectorCollisionBetweenTabAndSwitch() {
        val withTabDesc = nodes.map { if (it.text == "Будильник") it.copy(desc = "Будильник") else it }
        val selector = UiNodeSelector.fromFlat(contentDesc = "Будильник")!!
        assertTrue(ClickOcclusionPolicy.selectorCollidesWithTab(withTabDesc, selector))
    }

    @Test
    fun labelConsistentForEnable() {
        val toggle = ToggleSetPolicy.findToggleForTime(nodes, "13:30")!!
        val label = ClickTargetLabelPolicy.overlayAndSpeechLabel(toggle, desiredChecked = true, localeRu = true)
        assertEquals("Включаю будильник 13:30", label)
        assertFalse(label.contains("Отключено"))
    }

    @Test
    fun labelPrefersRowTimeOverGeneric() {
        val toggle = ToggleSetPolicy.findToggleForTime(nodes, "14:32")!!
        assertEquals("Выключаю будильник 14:32", ClickTargetLabelPolicy.overlayAndSpeechLabel(toggle, false))
        assertEquals("Нажимаю будильник 14:32", ClickTargetLabelPolicy.overlayAndSpeechLabel(toggle))
    }
}
