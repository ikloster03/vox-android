package ru.vox.feature.a11y

import android.view.accessibility.AccessibilityEvent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UserInterventionPolicyTest {

    @Test
    fun voxOwnActionWindow_doesNotPause() {
        assertFalse(
            UserInterventionPolicy.shouldAutoPause(
                executionActive = true,
                ownActionActive = true,
                eventType = AccessibilityEvent.TYPE_VIEW_CLICKED,
                eventPackage = "org.telegram.messenger",
            ),
        )
    }

    @Test
    fun userClick_whileRunning_pauses() {
        assertTrue(
            UserInterventionPolicy.shouldAutoPause(
                executionActive = true,
                ownActionActive = false,
                eventType = AccessibilityEvent.TYPE_VIEW_CLICKED,
                eventPackage = "org.telegram.messenger",
            ),
        )
    }

    @Test
    fun ownPackage_andSystem_ignored() {
        assertFalse(
            UserInterventionPolicy.shouldAutoPause(
                executionActive = true,
                ownActionActive = false,
                eventType = AccessibilityEvent.TYPE_VIEW_CLICKED,
                eventPackage = VoxAccessibilityService.OWN_PACKAGE,
            ),
        )
        assertFalse(
            UserInterventionPolicy.shouldAutoPause(
                executionActive = true,
                ownActionActive = false,
                eventType = AccessibilityEvent.TYPE_VIEW_CLICKED,
                eventPackage = "com.android.systemui",
            ),
        )
    }

    @Test
    fun idleExecution_ignored() {
        assertFalse(
            UserInterventionPolicy.shouldAutoPause(
                executionActive = false,
                ownActionActive = false,
                eventType = AccessibilityEvent.TYPE_VIEW_CLICKED,
                eventPackage = "org.telegram.messenger",
            ),
        )
    }

    @Test
    fun touchAndScrollAreUserEvents() {
        assertTrue(UserInterventionPolicy.isUserInteractionEventType(AccessibilityEvent.TYPE_TOUCH_INTERACTION_START))
        assertTrue(UserInterventionPolicy.isUserInteractionEventType(AccessibilityEvent.TYPE_VIEW_SCROLLED))
        assertTrue(UserInterventionPolicy.isUserInteractionEventType(AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED))
        assertFalse(UserInterventionPolicy.isUserInteractionEventType(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED))
    }

    @Test
    fun systemuiAndWindowContentChange_neverAutoPause() {
        assertFalse(
            UserInterventionPolicy.shouldAutoPause(
                executionActive = true,
                ownActionActive = false,
                eventType = AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
                eventPackage = "com.android.systemui",
            ),
        )
        assertFalse(
            UserInterventionPolicy.shouldAutoPause(
                executionActive = true,
                ownActionActive = false,
                eventType = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
                eventPackage = "com.android.systemui",
            ),
        )
        assertFalse(
            UserInterventionPolicy.shouldAutoPause(
                executionActive = true,
                ownActionActive = false,
                eventType = AccessibilityEvent.TYPE_VIEW_CLICKED,
                eventPackage = "com.android.systemui",
            ),
        )
    }
}
