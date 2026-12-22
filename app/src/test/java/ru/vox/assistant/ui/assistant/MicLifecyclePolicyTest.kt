package ru.vox.assistant.ui.assistant

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Mic lifecycle contracts for overlay/chat: no post-task auto-listen,
 * stop invalidates generation, late results never reach the agent.
 */
class MicLifecyclePolicyTest {

    @Test
    fun afterTaskDone_micDoesNotAutoRestart() {
        assertFalse(
            PostTtsAutoListenPolicy.shouldAutoListen(
                textMode = false,
                busy = false,
                speakDoneSeq = 7L,
                expectedSpeakSeq = 7L,
                awaitingConfirmation = false,
            ),
        )
    }

    @Test
    fun afterTtsDone_withoutConfirmation_noAutoListen() {
        assertFalse(
            PostTtsAutoListenPolicy.shouldAutoListen(
                textMode = false,
                busy = false,
                speakDoneSeq = 2L,
                expectedSpeakSeq = 2L,
            ),
        )
    }

    @Test
    fun onHideOrStop_lateFinalIsDropped() {
        val gate = SttListenGate()
        val token = gate.begin(reason = "overlay-open")
        gate.invalidate(reason = "overlay-onStop")
        assertFalse(gate.shouldAccept(token))
    }

    @Test
    fun onDismiss_lateFinalIsDropped() {
        val gate = SttListenGate()
        val token = gate.begin(reason = "listen")
        gate.invalidate(reason = "dismiss-or-barge-in")
        assertFalse(gate.shouldAccept(token))
    }

    @Test
    fun phraseAccepted_stopsListenGenerationImmediately() {
        val gate = SttListenGate()
        val token = gate.begin(reason = "listen")
        gate.invalidate(reason = "phrase-accepted")
        assertFalse(gate.shouldAccept(token))
        // A second late callback with the same token still drops.
        assertFalse(gate.shouldAccept(token))
    }

    @Test
    fun confirmationPrompt_mayAutoListenOnce() {
        assertTrue(
            PostTtsAutoListenPolicy.shouldAutoListen(
                textMode = false,
                busy = false,
                speakDoneSeq = 9L,
                expectedSpeakSeq = 9L,
                awaitingConfirmation = true,
            ),
        )
    }
}
