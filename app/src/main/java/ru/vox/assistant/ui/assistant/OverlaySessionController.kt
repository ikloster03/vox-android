package ru.vox.assistant.ui.assistant

/**
 * Pure helpers for overlay re-invocation and response presentation.
 * Kept free of Android UI so unit tests can cover reset / header logic.
 */
object OverlaySessionController {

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
