package ru.vox.feature.a11y

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionStopOverlayPolicyTest {

    @Test
    fun windowTitle_isVoxActionStop() {
        assertEquals("VoxActionStop", ActionStopOverlayPolicy.WINDOW_TITLE)
        assertTrue(ActionStopOverlayPolicy.isStopWindowTitle("VoxActionStop"))
        assertFalse(ActionStopOverlayPolicy.isStopWindowTitle("VoxActionHighlight"))
        assertFalse(ActionStopOverlayPolicy.isStopWindowTitle(null))
        assertTrue(ActionStopOverlayPolicy.isVoxOverlayWindowTitle("VoxActionStop"))
        assertTrue(ActionStopOverlayPolicy.isVoxOverlayWindowTitle("VoxActionHighlight"))
        assertTrue(AccessibilityWindowPicker.isActionStopTitle("VoxActionStop"))
        assertTrue(AccessibilityWindowPicker.isVoxActionOverlayTitle("VoxActionStop"))
    }

    @Test
    fun touchableFlags_excludeNotTouchable() {
        val notTouchable = 0x10
        val notFocusable = 0x08
        val notTouchModal = 0x20
        val layoutInScreen = 0x100
        val flags = ActionStopOverlayPolicy.combineWindowFlags(
            flagNotFocusable = notFocusable,
            flagNotTouchModal = notTouchModal,
            flagLayoutInScreen = layoutInScreen,
        )
        assertTrue(
            ActionStopOverlayPolicy.isTouchableStopFlags(
                flags = flags,
                flagNotTouchable = notTouchable,
                flagNotTouchModal = notTouchModal,
            ),
        )
        assertFalse(
            ActionStopOverlayPolicy.isTouchableStopFlags(
                flags = flags or notTouchable,
                flagNotTouchable = notTouchable,
                flagNotTouchModal = notTouchModal,
            ),
        )
    }

    @Test
    fun hostContext_requiresAccessibilityService() {
        assertTrue(ActionStopOverlayPolicy.isValidOverlayHostContext(true, false))
        assertFalse(ActionStopOverlayPolicy.isValidOverlayHostContext(false, false))
        assertFalse(ActionStopOverlayPolicy.isValidOverlayHostContext(true, true))
    }

    @Test
    fun layoutBottomEnd_clampsTinyAndInvertedScreens() {
        val tiny = ActionStopOverlayPolicy.layoutBottomEnd(
            screenW = 1f,
            screenH = 1f,
            density = 3f,
            insetBottom = 100f,
            insetEnd = 100f,
        )
        assertTrue(tiny.size >= ActionStopOverlayPolicy.MIN_TOUCH_DP * 3f - 0.1f)
        assertTrue(tiny.left >= 0f)
        assertTrue(tiny.top >= 0f)

        val zero = ActionStopOverlayPolicy.layoutBottomEnd(
            screenW = 0f,
            screenH = 0f,
            density = 2f,
            insetBottom = 0f,
        )
        assertTrue(zero.size > 0f)
        assertEquals(0f, zero.left, 0.01f)
        assertEquals(0f, zero.top, 0.01f)
    }

    @Test
    fun layoutBottomEnd_normalPhonePlacesBottomEnd() {
        val layout = ActionStopOverlayPolicy.layoutBottomEnd(
            screenW = 1080f,
            screenH = 2400f,
            density = 3f,
            insetBottom = 120f,
            insetEnd = 0f,
        )
        assertTrue(layout.left > 1080f / 2f)
        assertTrue(layout.top > 2400f / 2f)
        assertTrue(layout.size >= 56f * 3f - 0.1f)
    }

    @Test
    fun shouldShowStop_followsHighlightSessionAndSuppress() {
        assertTrue(ActionStopOverlayPolicy.shouldShowStop(true, false))
        assertFalse(ActionStopOverlayPolicy.shouldShowStop(true, true))
        assertFalse(ActionStopOverlayPolicy.shouldShowStop(false, false))
        assertFalse(ActionStopOverlayPolicy.shouldShowStop(false, true))
    }

    @Test
    fun fillAlpha_inSemiTransparentRange() {
        assertTrue(ActionStopOverlayPolicy.FILL_ALPHA in 0.60f..0.70f)
        assertTrue(ActionStopOverlayPolicy.MIN_TOUCH_DP >= 56f)
    }

    @Test
    fun talkBackLabel_ruAndEn() {
        assertEquals("Остановить агента", ActionStopOverlayPolicy.talkBackLabel(true))
        assertEquals("Stop agent", ActionStopOverlayPolicy.talkBackLabel(false))
    }
}
