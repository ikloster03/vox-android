package ru.vox.assistant.ui.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SttListenGateTest {

    @Test
    fun begin_thenAccept_matchingToken() {
        val gate = SttListenGate()
        val token = gate.begin(reason = "listen")
        assertTrue(gate.shouldAccept(token))
        assertEquals(token, gate.current())
        assertEquals("listen", gate.lastBeginReason)
    }

    @Test
    fun invalidate_dropsPreviousToken() {
        val gate = SttListenGate()
        val token = gate.begin(reason = "listen")
        gate.invalidate(reason = "overlay-onStop")
        assertFalse(gate.shouldAccept(token))
        assertEquals("overlay-onStop", gate.lastInvalidateReason)
    }

    @Test
    fun lateResult_afterPhraseAccepted_isDropped() {
        val gate = SttListenGate()
        val token = gate.begin(reason = "listen")
        gate.invalidate(reason = "phrase-accepted")
        assertFalse(SttListenGate.shouldAccept(gate.current(), token))
        assertFalse(gate.shouldAccept(token))
    }

    @Test
    fun zeroOrStaleToken_neverAccepted() {
        assertFalse(SttListenGate.shouldAccept(activeGeneration = 3, callbackGeneration = 0))
        assertFalse(SttListenGate.shouldAccept(activeGeneration = 3, callbackGeneration = 2))
        assertTrue(SttListenGate.shouldAccept(activeGeneration = 3, callbackGeneration = 3))
    }

    @Test
    fun newBegin_invalidatesPreviousListen() {
        val gate = SttListenGate()
        val first = gate.begin(reason = "first")
        val second = gate.begin(reason = "second")
        assertFalse(gate.shouldAccept(first))
        assertTrue(gate.shouldAccept(second))
    }
}
