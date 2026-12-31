package ru.vox.assistant.data.scenarios

/**
 * Maps agent turn outcomes of custom scenarios to run statuses (pure).
 *
 * Session [ru.vox.assistant.ui.assistant.AgentSessionController] already sets
 * `lastTurnFailed` from [ru.vox.core.agent.AgentTurnOutcome.reportsAsFailure];
 * this classifier consumes those session signals via [TurnOutcome.error] /
 * [TurnOutcome.stalled] and must not re-infer success from assistant wording alone
 * when tools ran. Cancellation / abandoned confirmation stay SKIPPED.
 */
object ScenarioResultClassifier {

    data class TurnOutcome(
        val cancelled: Boolean = false,
        val error: String? = null,
        val assistantText: String? = null,
        val toolsUsed: List<String> = emptyList(),
        val stalled: Boolean = false,
        val awaitingConfirmationAbandoned: Boolean = false,
    )

    fun classify(outcome: TurnOutcome): Pair<ScenarioRunStatus, String> {
        if (outcome.cancelled) return ScenarioRunStatus.SKIPPED to "stopped"
        if (outcome.awaitingConfirmationAbandoned) {
            return ScenarioRunStatus.SKIPPED to "confirmation_declined"
        }
        val text = outcome.assistantText.orEmpty()
        if (looksUnsupported(text)) return ScenarioRunStatus.UNSUPPORTED to "agent_unsupported"
        if (outcome.stalled) return ScenarioRunStatus.FAILED to "agent_stalled"
        if (!outcome.error.isNullOrBlank()) return ScenarioRunStatus.FAILED to outcome.error
        if (looksFailed(text)) return ScenarioRunStatus.FAILED to "agent_reported_failure"
        if (text.trimEnd().endsWith("?")) return ScenarioRunStatus.SKIPPED to "agent_asked_question"
        if (outcome.toolsUsed.none { it !in PASSIVE_TOOLS }) {
            return ScenarioRunStatus.FAILED to "no_tools_used"
        }
        return ScenarioRunStatus.PASSED to "agent_completed"
    }

    fun looksUnsupported(text: String): Boolean {
        val t = text.lowercase()
        return t.contains("unsupported") ||
            t.contains("не поддержива") ||
            t.contains("нет мирового") ||
            t.contains("no world clock") ||
            t.contains("world clock is unavailable")
    }

    fun looksFailed(text: String): Boolean {
        val t = text.lowercase()
        return t.contains("не удалось") ||
            t.contains("failed") ||
            t.contains("ошибка") ||
            t.contains("частично")
    }

    private val PASSIVE_TOOLS = setOf("update_progress", "wait_for")
}
