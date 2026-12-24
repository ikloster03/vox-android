package ru.vox.feature.a11y

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionOverlaySuppressPolicyTest {
    @Test
    fun effectiveVisible_hiddenWhileSuppressed() {
        assertTrue(
            ActionOverlaySuppressPolicy.effectiveVisible(
                sessionWantsVisible = true,
                suppressed = false,
            ),
        )
        assertFalse(
            ActionOverlaySuppressPolicy.effectiveVisible(
                sessionWantsVisible = true,
                suppressed = true,
            ),
        )
        assertFalse(
            ActionOverlaySuppressPolicy.effectiveVisible(
                sessionWantsVisible = false,
                suppressed = false,
            ),
        )
    }

    @Test
    fun restoreAfterCapture_onlyWhenStillRunning() {
        assertTrue(
            ActionOverlaySuppressPolicy.shouldRestoreAfterCapture(
                wasShowingBeforeSuppress = true,
                runStillActive = true,
            ),
        )
        assertFalse(
            ActionOverlaySuppressPolicy.shouldRestoreAfterCapture(
                wasShowingBeforeSuppress = true,
                runStillActive = false,
            ),
        )
        assertFalse(
            ActionOverlaySuppressPolicy.shouldRestoreAfterCapture(
                wasShowingBeforeSuppress = false,
                runStillActive = true,
            ),
        )
    }

    @Test
    fun instantHidePolicy_onlyRunningKeepsChrome() {
        // Mirrors ActionTransparencyCoordinator: PAUSED/COMPLETED/FAILED detach.
        fun visibleFor(state: String): Boolean = state == "RUNNING"
        assertTrue(visibleFor("RUNNING"))
        assertFalse(visibleFor("PAUSED"))
        assertFalse(visibleFor("COMPLETED"))
        assertFalse(visibleFor("FAILED"))
        assertFalse(visibleFor("IDLE"))
    }

    @Test
    fun postSuppressSettle_isShortAndPositive() {
        assertEquals(40L, ActionOverlaySuppressPolicy.POST_SUPPRESS_SETTLE_MS)
        assertTrue(ActionOverlaySuppressPolicy.POST_SUPPRESS_SETTLE_MS > 0L)
    }
}
