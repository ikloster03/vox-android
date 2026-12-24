package ru.vox.assistant.ui.assistant

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.core.agent.AgentOrchestrator
import ru.vox.core.agent.BuiltinTools

class VoiceCallHandoffSessionPolicyTest {

    @Test
    fun successfulHandoff_suppressesTts_dismissesOverlay_marksCompleted() {
        val effects = VoiceCallHandoffSessionPolicy.effectsFor(
            AgentOrchestrator.TurnResult(
                assistantText = "Звоню: Жена ❤️ (+79644260212).",
                toolOutputs = listOf("Звоню: Жена ❤️ (+79644260212)."),
                toolsUsed = listOf(BuiltinTools.CALL_CONTACT),
                voiceCallHandoff = true,
            ),
        )
        assertTrue(effects.suppressPostTurnTts)
        assertTrue(effects.dismissOverlay)
        assertTrue(effects.markCompleted)
    }

    @Test
    fun failedTurn_doesNotHandoff() {
        val effects = VoiceCallHandoffSessionPolicy.effectsFor(
            AgentOrchestrator.TurnResult(
                assistantText = null,
                error = "Нет доступа к контактам.",
                toolsUsed = listOf(BuiltinTools.CALL_CONTACT),
                voiceCallHandoff = false,
            ),
        )
        assertFalse(effects.suppressPostTurnTts)
        assertFalse(effects.dismissOverlay)
        assertFalse(effects.markCompleted)
    }

    @Test
    fun normalSuccessWithoutHandoff_keepsTtsAndOverlay() {
        val effects = VoiceCallHandoffSessionPolicy.effectsFor(
            AgentOrchestrator.TurnResult(
                assistantText = "Погода: ясно, +5°C.",
                toolsUsed = listOf(BuiltinTools.GET_WEATHER),
                voiceCallHandoff = false,
            ),
        )
        assertFalse(effects.suppressPostTurnTts)
        assertFalse(effects.dismissOverlay)
        assertTrue(effects.markCompleted)
    }

    @Test
    fun handoffFlagIgnoredWhenErrorPresent() {
        val effects = VoiceCallHandoffSessionPolicy.effectsFor(
            AgentOrchestrator.TurnResult(
                assistantText = "Звоню: мама",
                error = "llm failure",
                voiceCallHandoff = true,
            ),
        )
        assertFalse(effects.suppressPostTurnTts)
        assertFalse(effects.dismissOverlay)
        assertFalse(effects.markCompleted)
    }

    @Test
    fun stepBudgetExhausted_doesNotMarkCompleted() {
        val effects = VoiceCallHandoffSessionPolicy.effectsFor(
            AgentOrchestrator.TurnResult(
                assistantText = "Continue?",
                stepBudgetExhausted = true,
                recordActionMemory = false,
            ),
        )
        assertFalse(effects.markCompleted)
    }

    @Test
    fun stalled_doesNotMarkCompleted() {
        val effects = VoiceCallHandoffSessionPolicy.effectsFor(
            AgentOrchestrator.TurnResult(
                assistantText = "Goal not completed",
                stalled = true,
                recordActionMemory = false,
            ),
        )
        assertFalse(effects.markCompleted)
    }

    @Test
    fun localTimeFastPath_skipsActionMemoryButStillMarksCompleted() {
        // Regression: recordActionMemory=false alone used to PAUSE Plan with agent_error
        // after a correct spoken local time answer.
        val effects = VoiceCallHandoffSessionPolicy.effectsFor(
            AgentOrchestrator.TurnResult(
                assistantText = "Сейчас 15:41, четверг, 24 декабря 2026.",
                toolOutputs = listOf("Сейчас 15:41, четверг, 24 декабря 2026."),
                toolsUsed = listOf(BuiltinTools.GET_CURRENT_TIME),
                recordActionMemory = false,
            ),
        )
        assertTrue(effects.markCompleted)
        assertFalse(effects.suppressPostTurnTts)
    }
}
