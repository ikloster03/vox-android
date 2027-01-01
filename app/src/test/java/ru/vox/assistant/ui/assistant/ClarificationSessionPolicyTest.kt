package ru.vox.assistant.ui.assistant

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.core.agent.AgentOrchestrator
import ru.vox.core.agent.AgentTurnOutcome

class ClarificationSessionPolicyTest {

    @Test
    fun clarification_doesNotMarkCompleted_andIsNotVoiceConfirmation() {
        val result = AgentOrchestrator.TurnResult(
            assistantText = "Кому написать?",
            awaitingClarification = true,
            recordActionMemory = false,
            outcome = AgentTurnOutcome.NeedsInput,
        )
        val effects = VoiceCallHandoffSessionPolicy.effectsFor(result)
        assertFalse(effects.markCompleted)
        assertFalse(result.awaitingConfirmation)
        assertTrue(result.awaitingClarification)
    }

    @Test
    fun clarification_mayAutoListenAsAnswering() {
        assertTrue(
            PostTtsAutoListenPolicy.shouldAutoListen(
                textMode = false,
                busy = false,
                speakDoneSeq = 4L,
                expectedSpeakSeq = 4L,
                awaitingConfirmation = false,
                awaitingClarification = true,
            ),
        )
        assertFalse(
            PostTtsAutoListenPolicy.shouldAutoListen(
                textMode = false,
                busy = false,
                speakDoneSeq = 4L,
                expectedSpeakSeq = 4L,
                awaitingConfirmation = false,
                awaitingClarification = false,
            ),
        )
    }

    @Test
    fun clarificationAutoListen_isNotConfirmationMode() {
        assertFalse(
            OverlayListenMode.forConfirmationListen(
                awaitingConfirmation = false,
                awaitingClarification = true,
            ),
        )
        assertTrue(
            OverlayListenMode.forConfirmationListen(
                awaitingConfirmation = true,
                awaitingClarification = false,
            ),
        )
    }
}
