package ru.vox.feature.a11y

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToggleFlapGuardTest {

    @Test
    fun blocksThirdFlip() {
        val guard = ToggleFlapGuard()
        assertTrue(guard.tryRecordFlip("time:13:30"))
        assertTrue(guard.tryRecordFlip("time:13:30"))
        assertTrue(guard.wouldBlock("time:13:30"))
        assertFalse(guard.tryRecordFlip("time:13:30"))
        assertEquals(2, guard.flipCount("time:13:30"))
    }

    @Test
    fun otherRowsIndependent() {
        val guard = ToggleFlapGuard()
        assertTrue(guard.tryRecordFlip("time:13:30"))
        assertTrue(guard.tryRecordFlip("time:13:30"))
        assertTrue(guard.tryRecordFlip("time:14:32"))
        assertFalse(guard.wouldBlock("time:14:32"))
    }

    @Test
    fun resetClears() {
        val guard = ToggleFlapGuard()
        guard.tryRecordFlip("time:13:30")
        guard.tryRecordFlip("time:13:30")
        guard.reset()
        assertFalse(guard.wouldBlock("time:13:30"))
        assertTrue(guard.tryRecordFlip("time:13:30"))
    }
}
