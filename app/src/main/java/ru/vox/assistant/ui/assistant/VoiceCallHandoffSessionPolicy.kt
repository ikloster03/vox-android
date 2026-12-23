package ru.vox.assistant.ui.assistant

import ru.vox.core.agent.AgentOrchestrator

/**
 * Pure session decisions after a ReAct [AgentOrchestrator.TurnResult].
 * Keeps voice-call handoff effects testable without Android TTS / Activity.
 */
object VoiceCallHandoffSessionPolicy {

    data class Effects(
        /** Stop in-flight step TTS and do not start post-turn speak. */
        val suppressPostTurnTts: Boolean,
        /** Bump [AgentSessionController.State.dismissOverlaySeq] so OverlayActivity finishes. */
        val dismissOverlay: Boolean,
        /** Mark ActionStep / Plan completed (same as a normal successful turn). */
        val markCompleted: Boolean,
    )

    fun effectsFor(result: AgentOrchestrator.TurnResult): Effects {
        val incomplete = result.stepBudgetExhausted ||
            result.stalled ||
            !result.recordActionMemory
        val handoff = result.voiceCallHandoff && result.error == null && !incomplete
        return Effects(
            suppressPostTurnTts = handoff,
            dismissOverlay = handoff,
            markCompleted = result.error == null && !incomplete,
        )
    }
}
