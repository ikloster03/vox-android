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
}
