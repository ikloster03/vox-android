package ru.vox.assistant.data.scenarios

/**
 * Maps agent turn outcomes to scenario run statuses (pure).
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

    fun classify(
        definition: ScenarioDefinition,
        outcome: TurnOutcome,
    ): ScenarioRunStatus {
        if (outcome.cancelled) return ScenarioRunStatus.SKIPPED
        if (outcome.awaitingConfirmationAbandoned) return ScenarioRunStatus.SKIPPED
        val text = outcome.assistantText.orEmpty()
        if (looksUnsupported(text)) return ScenarioRunStatus.UNSUPPORTED
        if (outcome.stalled) return ScenarioRunStatus.FAILED
        if (!outcome.error.isNullOrBlank()) return ScenarioRunStatus.FAILED
        if (looksFailed(text)) return ScenarioRunStatus.FAILED
        // Mutating delete without tools is suspicious — treat as failed unless text claims skip.
        if (definition.deletesArtifactLabel != null &&
            outcome.toolsUsed.isEmpty() &&
            looksSkippedDelete(text)
        ) {
            return ScenarioRunStatus.SKIPPED
        }
        return ScenarioRunStatus.PASSED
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

    fun looksSkippedDelete(text: String): Boolean {
        val t = text.lowercase()
        return t.contains("не удалял") ||
            t.contains("не найден") ||
            t.contains("не идентифиц") ||
            t.contains("skip") ||
            t.contains("cannot identify") ||
            t.contains("not found")
    }
}
