package ru.vox.feature.a11y

import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class VoxActionMarkerTest {

    private var now = 1_000L

    @Before
    fun setUp() {
        now = 1_000L
        VoxActionMarker.clear()
        VoxActionMarker.setClockForTests { now }
    }

    @After
    fun tearDown() {
        VoxActionMarker.clear()
        VoxActionMarker.resetClock()
    }

    @Test
    fun markVoxAction_activeUntilDeadline() {
        VoxActionMarker.markVoxAction(durationMs = 500)
        assertTrue(VoxActionMarker.isOwnActionActive())
        now = 1_400L
        assertTrue(VoxActionMarker.isOwnActionActive())
        now = 1_600L
        assertFalse(VoxActionMarker.isOwnActionActive())
    }

    @Test
    fun extendsExistingWindow() {
        VoxActionMarker.markVoxAction(durationMs = 200)
        now = 1_100L
        VoxActionMarker.markVoxAction(durationMs = 800)
        now = 1_500L
        assertTrue(VoxActionMarker.isOwnActionActive())
        now = 2_000L
        assertFalse(VoxActionMarker.isOwnActionActive())
    }
}
