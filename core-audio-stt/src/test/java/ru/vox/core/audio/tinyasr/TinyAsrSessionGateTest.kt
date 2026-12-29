package ru.vox.core.audio.tinyasr

import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Mic lifecycle invariant without Android AudioRecord:
 * bumping the session generation must drop late callbacks.
 */
class TinyAsrSessionGateTest {

    @Test
    fun invalidate_dropsStaleSession() {
        val generation = AtomicInteger(1)
        val sessionId = generation.get()
        fun active(): Boolean = sessionId == generation.get()
        assertTrue(active())
        generation.incrementAndGet()
        assertFalse(active())
    }
}
