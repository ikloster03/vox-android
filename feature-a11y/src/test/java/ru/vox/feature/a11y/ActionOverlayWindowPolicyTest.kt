package ru.vox.feature.a11y

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionOverlayWindowPolicyTest {
    @Test
    fun validHost_requiresAccessibilityService_notApplicationContext() {
        assertTrue(
            ActionOverlayWindowPolicy.isValidOverlayHostContext(
                isAccessibilityService = true,
                isApplicationContext = false,
            ),
        )
        assertFalse(
            ActionOverlayWindowPolicy.isValidOverlayHostContext(
                isAccessibilityService = false,
                isApplicationContext = true,
            ),
        )
        assertFalse(
            ActionOverlayWindowPolicy.isValidOverlayHostContext(
                isAccessibilityService = true,
                isApplicationContext = true,
            ),
        )
        assertFalse(
            ActionOverlayWindowPolicy.isValidOverlayHostContext(
                isAccessibilityService = false,
                isApplicationContext = false,
            ),
        )
    }

    @Test
    fun talkBackSafeFlags_requireNotTouchableAndNotFocusable() {
        val notTouchable = 0x00000010
        val notFocusable = 0x00000008
        val notTouchModal = 0x00000020
        val layoutInScreen = 0x00000100
        val layoutNoLimits = 0x00000200
        val flags = ActionOverlayWindowPolicy.combineWindowFlags(
            flagNotTouchable = notTouchable,
            flagNotFocusable = notFocusable,
            flagNotTouchModal = notTouchModal,
            flagLayoutInScreen = layoutInScreen,
            flagLayoutNoLimits = layoutNoLimits,
        )
        assertTrue(
            ActionOverlayWindowPolicy.isTalkBackSafeFlags(
                flags = flags,
                flagNotTouchable = notTouchable,
                flagNotFocusable = notFocusable,
            ),
        )
        assertFalse(
            ActionOverlayWindowPolicy.isTalkBackSafeFlags(
                flags = layoutInScreen,
                flagNotTouchable = notTouchable,
                flagNotFocusable = notFocusable,
            ),
        )
        // All five bits must be present.
        assertEquals(
            notTouchable or notFocusable or notTouchModal or layoutInScreen or layoutNoLimits,
            flags,
        )
    }

    @Test
    fun cutoutMode_alwaysOnApi30Plus_shortEdgesBelow() {
        assertEquals(
            ActionOverlayWindowPolicy.CUTOUT_MODE_ALWAYS,
            ActionOverlayWindowPolicy.layoutInDisplayCutoutMode(30),
        )
        assertEquals(
            ActionOverlayWindowPolicy.CUTOUT_MODE_ALWAYS,
            ActionOverlayWindowPolicy.layoutInDisplayCutoutMode(33),
        )
        assertEquals(
            ActionOverlayWindowPolicy.CUTOUT_MODE_ALWAYS,
            ActionOverlayWindowPolicy.layoutInDisplayCutoutMode(36),
        )
        assertEquals(
            ActionOverlayWindowPolicy.CUTOUT_MODE_SHORT_EDGES,
            ActionOverlayWindowPolicy.layoutInDisplayCutoutMode(29),
        )
        assertEquals(
            ActionOverlayWindowPolicy.CUTOUT_MODE_SHORT_EDGES,
            ActionOverlayWindowPolicy.layoutInDisplayCutoutMode(28),
        )
    }

    @Test
    fun fitInsetsClearedOnApi30Plus_andWindowAnimationsZero() {
        assertTrue(ActionOverlayWindowPolicy.shouldClearFitInsetsTypes(30))
        assertTrue(ActionOverlayWindowPolicy.shouldClearFitInsetsTypes(31))
        assertFalse(ActionOverlayWindowPolicy.shouldClearFitInsetsTypes(29))
        assertEquals(0, ActionOverlayWindowPolicy.WINDOW_ANIMATIONS)
    }

    @Test
    fun overlayWindowTitle_matchesVoxActionHighlight() {
        assertEquals("VoxActionHighlight", ActionOverlayWindowPolicy.WINDOW_TITLE)
        assertTrue(ActionOverlayWindowPolicy.isOverlayWindowTitle("VoxActionHighlight"))
        assertFalse(ActionOverlayWindowPolicy.isOverlayWindowTitle("Other"))
        assertFalse(ActionOverlayWindowPolicy.isOverlayWindowTitle(null))
        assertTrue(AccessibilityWindowPicker.isActionHighlightTitle("VoxActionHighlight"))
        assertTrue(AccessibilityWindowPicker.isVoxActionOverlayTitle("VoxActionHighlight"))
        assertTrue(AccessibilityWindowPicker.isVoxActionOverlayTitle("VoxActionStop"))
        assertFalse(AccessibilityWindowPicker.isVoxActionOverlayTitle("Telegram"))
    }

    @Test
    fun describeHostContext_includesClassAndFlags() {
        val line = ActionOverlayWindowPolicy.describeHostContext(
            className = "ru.vox.feature.a11y.VoxAccessibilityService",
            isAccessibilityService = true,
            isApplicationContext = false,
        )
        assertTrue(line.contains("VoxAccessibilityService"))
        assertTrue(line.contains("a11yService=true"))
        assertTrue(line.contains("applicationContext=false"))
        assertEquals(
            "class=android.app.Application a11yService=false applicationContext=true",
            ActionOverlayWindowPolicy.describeHostContext(
                className = "android.app.Application",
                isAccessibilityService = false,
                isApplicationContext = true,
            ),
        )
    }

    @Test
    fun agslEdgeDisabled_forHyperOsCrashSafety() {
        // Production must use Canvas stroke — AGSL RuntimeShader hard-killed
        // Xiaomi HyperOS / API 36 processes on first overlay show.
        assertFalse(ActionHighlightOverlay.ENABLE_AGSL_EDGE)
    }

    @Test
    fun accessibilityDisconnectedMessage_isActionable() {
        assertTrue(
            AccessibilityServiceMessages.DISCONNECTED.contains("Специальных возможностей"),
        )
        assertEquals(
            AccessibilityServiceMessages.DISCONNECTED,
            AccessibilityServiceMessages.forMissingInstance(settingsEnabled = true),
        )
        assertEquals(
            AccessibilityServiceMessages.NOT_ACTIVE,
            AccessibilityServiceMessages.forMissingInstance(settingsEnabled = false),
        )
    }
}
