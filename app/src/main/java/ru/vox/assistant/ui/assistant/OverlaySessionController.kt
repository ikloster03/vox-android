package ru.vox.assistant.ui.assistant

import ru.vox.core.agent.VoiceConfirmationMatcher

/**
 * Pure helpers for overlay re-invocation and response presentation.
 * Kept free of Android UI so unit tests can cover reset / header logic.
 */
object OverlaySessionController {

    /** Overlay voice + typed confirmation replies share one matcher decision. */
    enum class ConfirmationReply {
        CONFIRM,
        CANCEL,
        REPROMPT,
    }

    data class Snapshot(
        val phase: AssistUiPhase = AssistUiPhase.Listening,
        val partial: String = "",
        val userPhrase: String = "",
        val responseText: String = "",
        val confirmationSummary: String? = null,
        val statusLine: String = "",
        val busy: Boolean = false,
        val textMode: Boolean = false,
        val typedCommand: String = "",
    )

    /**
     * Route a confirmation-phase utterance (voice STT or typed) through
     * [VoiceConfirmationMatcher] — the same authority used by [ru.vox.core.agent.ConfirmationGuard].
     */
    fun resolveConfirmationReply(utterance: String): ConfirmationReply =
        when (VoiceConfirmationMatcher.match(utterance)) {
            VoiceConfirmationMatcher.Result.CONFIRM -> ConfirmationReply.CONFIRM
            VoiceConfirmationMatcher.Result.CANCEL -> ConfirmationReply.CANCEL
            VoiceConfirmationMatcher.Result.UNKNOWN -> ConfirmationReply.REPROMPT
        }

    /**
     * Restart listening when a fresh invocation id arrives (long-press while overlay is open).
     * A zero id is treated as "unspecified" and does not force a restart by itself.
     */
    fun shouldRestartSession(previousInvocationId: Long, newInvocationId: Long): Boolean =
        newInvocationId != 0L && newInvocationId != previousInvocationId

    /** Clean initial / re-invocation listening state. */
    fun resetToListening(listeningLabel: String): Snapshot =
        Snapshot(
            phase = AssistUiPhase.Listening,
            statusLine = listeningLabel,
        )

    /**
     * Short status header for [AssistUiPhase.Response] — must not repeat the body shown under «Ответ».
     */
    fun responseStatusHeader(doneLabel: String): String = doneLabel

    /**
     * Short status header for [AssistUiPhase.Confirmation] — body stays in the confirmation block.
     */
    fun confirmationStatusHeader(confirmTitle: String): String = confirmTitle

    fun resolveInvocationId(extraId: Long, fallbackNanos: Long): Long =
        if (extraId != 0L) extraId else fallbackNanos
}
