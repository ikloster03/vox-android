package ru.vox.assistant.ui.assistant

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScrollActionHelpersTest {

    @Test
    fun recognizesScrollAliasesAndDirection() {
        assertTrue(isScrollAction("scroll", null))
        assertTrue(isScrollAction("scroll_down", null))
        assertTrue(isScrollAction("scroll_up", null))
        assertTrue(isScrollAction("ui_noop", "down"))
        assertFalse(isScrollAction("click", null))
        assertTrue(isScrollBackward("scroll_up", null))
        assertTrue(isScrollBackward("scroll", "up"))
        assertFalse(isScrollBackward("scroll_down", null))
        assertFalse(isScrollBackward("scroll", "down"))
    }
}
