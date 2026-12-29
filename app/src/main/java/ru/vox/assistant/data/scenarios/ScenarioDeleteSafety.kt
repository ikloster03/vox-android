package ru.vox.assistant.data.scenarios

/**
 * Pure delete-safety policy for Explorer scenarios.
 * Deletes may only target artifacts the run itself created and identified.
 */
object ScenarioDeleteSafety {

    enum class DeleteDecision {
        ALLOW,
        SKIP_UNIDENTIFIED,
        REFUSE,
    }

    data class ArtifactPlan(
        val creates: List<String>,
        val deletes: List<String>,
    ) {
        fun isEmpty(): Boolean = creates.isEmpty() && deletes.isEmpty()

        fun confirmationLinesRu(): List<String> {
            val lines = mutableListOf<String>()
            for (label in creates) {
                lines += "Будет создан тестовый элемент «$label»"
            }
            for (label in deletes) {
                lines += "Будет удалён тестовый элемент «$label»"
            }
            return lines
        }

        fun confirmationLinesEn(): List<String> {
            val lines = mutableListOf<String>()
            for (label in creates) {
                lines += "Will create test item «$label»"
            }
            for (label in deletes) {
                lines += "Will delete test item «$label»"
            }
            return lines
        }
    }

    fun requiresConfirmation(scenarios: List<ScenarioDefinition>): Boolean =
        scenarios.any { it.deletesArtifactLabel != null || it.cleanupScenarioId != null }

    fun artifactPlan(scenarios: List<ScenarioDefinition>): ArtifactPlan {
        val creates = linkedSetOf<String>()
        val deletes = linkedSetOf<String>()
        for (s in scenarios) {
            s.createsArtifactLabel?.trim()?.takeIf { it.isNotEmpty() }?.let { creates += it }
            s.deletesArtifactLabel?.trim()?.takeIf { it.isNotEmpty() }?.let { deletes += it }
        }
        // Cleanup targets count as deletes for confirmation.
        val byId = scenarios.associateBy { it.id }
        for (s in scenarios) {
            val cleanupId = s.cleanupScenarioId ?: continue
            byId[cleanupId]?.deletesArtifactLabel?.trim()?.takeIf { it.isNotEmpty() }
                ?.let { deletes += it }
            // If cleanup id not in the run list, still warn using known pack defs.
            if (cleanupId !in byId) {
                BuiltinScenarioPacks.all().firstOrNull { it.id == cleanupId }
                    ?.deletesArtifactLabel?.trim()?.takeIf { it.isNotEmpty() }
                    ?.let { deletes += it }
            }
        }
        return ArtifactPlan(creates = creates.toList(), deletes = deletes.toList())
    }

    /**
     * @param label artifact the delete step wants to remove
     * @param trackedLabels labels created earlier in this run
     * @param positivelyIdentified UI/verifier confirmed the artifact on screen
     */
    fun canDeleteArtifact(
        label: String?,
        trackedLabels: Set<String>,
        positivelyIdentified: Boolean,
    ): DeleteDecision {
        val key = label?.trim().orEmpty()
        if (key.isEmpty()) return DeleteDecision.REFUSE
        if (key !in trackedLabels) return DeleteDecision.REFUSE
        if (!positivelyIdentified) return DeleteDecision.SKIP_UNIDENTIFIED
        return DeleteDecision.ALLOW
    }

    fun trackCreated(tracker: MutableSet<String>, label: String?) {
        label?.trim()?.takeIf { it.isNotEmpty() }?.let { tracker += it }
    }
}
