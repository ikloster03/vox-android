package ru.vox.core.agent

/**
 * Optional hook run for SENSITIVE tools before [ConfirmationGuard.beforeExecute].
 * Lets the app resolve Plan targets (and similar) so confirmation binds to a
 * concrete id + displayed summary instead of a raw spoken label.
 */
fun interface SensitiveCallPreparer {
    suspend fun prepare(
        toolName: String,
        arguments: String,
        defaultSummary: String,
    ): SensitiveCallPrep
}

sealed class SensitiveCallPrep {
    /** Keep the original arguments and summary. */
    data object Passthrough : SensitiveCallPrep()

    /** Rewrite pending args/summary before publishing confirmation. */
    data class Ready(val arguments: String, val summary: String) : SensitiveCallPrep()

    /** Ask the user to choose; do not publish a pending confirmation. */
    data class Clarify(
        val question: String,
        val agentHint: String? = null,
        val choiceIds: List<String> = emptyList(),
        val choiceTitles: List<String> = emptyList(),
        val choiceDetails: List<String> = emptyList(),
        val choiceStatuses: List<String> = emptyList(),
    ) : SensitiveCallPrep()

    /** Hard failure before confirmation (not found / store unreadable). */
    data class Fail(val message: String) : SensitiveCallPrep()
}
