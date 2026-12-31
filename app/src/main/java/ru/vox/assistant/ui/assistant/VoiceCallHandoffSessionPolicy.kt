package ru.vox.assistant.ui.assistant

import ru.vox.core.agent.AgentOrchestrator
import ru.vox.core.agent.AgentTurnOutcome

/**
 * Pure session decisions after a ReAct [AgentOrchestrator.TurnResult].
 * Keeps voice-call handoff effects testable without Android TTS / Activity.
 *
 * Plan completion, overlay dismiss and recipe eligibility come only from
 * [AgentTurnOutcome] — never from a null error or assistant wording.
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
        val completed = when (val outcome = result.outcome) {
            AgentTurnOutcome.Completed -> true
            AgentTurnOutcome.NeedsInput,
            AgentTurnOutcome.Rejected,
            AgentTurnOutcome.Failed,
            AgentTurnOutcome.Stalled,
            AgentTurnOutcome.Exhausted -> false
        }
        val handoff = result.voiceCallHandoff && completed
        return Effects(
            suppressPostTurnTts = handoff,
            dismissOverlay = handoff,
            markCompleted = completed,
        )
    }
}
