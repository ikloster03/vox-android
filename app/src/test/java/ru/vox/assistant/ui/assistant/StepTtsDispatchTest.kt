package ru.vox.assistant.ui.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StepTtsDispatchTest {

    @Test
    fun sanitize_keepsHumanStepPhrase() {
        val out = StepTtsDispatch.sanitizeStepPhrase("Открываю Telegram")
        assertTrue(out.contains("Открываю"))
        assertTrue(out.contains("Telegram"))
    }

    @Test
    fun decide_speaksWhenReady() {
        assertEquals(
            StepTtsDispatch.Action.SPEAK_NOW,
            StepTtsDispatch.decide(ttsReady = true, sanitizedPhrase = "Ввожу текст"),
        )
    }

    @Test
    fun decide_retriesWhenNotReady() {
        assertEquals(
            StepTtsDispatch.Action.RETRY_WHEN_READY,
            StepTtsDispatch.decide(ttsReady = false, sanitizedPhrase = "Ввожу текст"),
        )
    }

    @Test
    fun decide_skipsBlank() {
        assertEquals(
            StepTtsDispatch.Action.SKIP_BLANK,
            StepTtsDispatch.decide(ttsReady = true, sanitizedPhrase = "  "),
        )
    }

    @Test
    fun stepUtteranceIgnoredForAutoListen() {
        assertTrue(StepTtsDispatch.shouldIgnoreUtteranceForAutoListen(StepTtsDispatch.UTTERANCE_STEP))
        assertFalse(StepTtsDispatch.shouldIgnoreUtteranceForAutoListen(AgentSessionController.UTTERANCE_ASSIST))
        assertFalse(StepTtsDispatch.shouldIgnoreUtteranceForAutoListen(null))
    }
}
