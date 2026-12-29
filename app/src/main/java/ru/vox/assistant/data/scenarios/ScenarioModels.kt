package ru.vox.assistant.data.scenarios

import ru.vox.core.data.scenarios.ScenarioType

enum class ScenarioRunStatus {
    PASSED,
    FAILED,
    SKIPPED,
    UNSUPPORTED,
}

enum class ScenarioCleanupStatus {
    NOT_NEEDED,
    PASSED,
    FAILED,
    SKIPPED,
    PENDING,
}

data class ScenarioStep(
    val id: String,
    val titleRu: String,
    val titleEn: String,
    val hint: String? = null,
)

data class ScenarioDefinition(
    val id: String,
    val categoryId: String,
    val titleRu: String,
    val titleEn: String,
    val type: ScenarioType,
    val enabledDefault: Boolean = true,
    val prompt: String,
    val promptEn: String = prompt,
    val steps: List<ScenarioStep> = emptyList(),
    val verifierId: String? = null,
    val mutating: Boolean = false,
    val cleanupScenarioId: String? = null,
    val createsArtifactLabel: String? = null,
    val deletesArtifactLabel: String? = null,
) {
    fun title(localeIsRu: Boolean): String = if (localeIsRu) titleRu else titleEn
    fun promptFor(localeIsRu: Boolean): String = if (localeIsRu) prompt else promptEn
}

data class Scenario(
    val definition: ScenarioDefinition,
    val enabled: Boolean,
) {
    val id: String get() = definition.id
    val categoryId: String get() = definition.categoryId
    val type: ScenarioType get() = definition.type
    val mutating: Boolean get() = definition.mutating
}

data class ScenarioStepResult(
    val stepId: String,
    val status: ScenarioRunStatus,
    val detail: String? = null,
)

data class ScenarioResult(
    val scenarioId: String,
    val categoryId: String,
    val packageName: String?,
    val appLabel: String?,
    val status: ScenarioRunStatus,
    val steps: List<ScenarioStepResult> = emptyList(),
    val durationMs: Long = 0L,
    val verifierDetail: String? = null,
    val cleanupStatus: ScenarioCleanupStatus = ScenarioCleanupStatus.NOT_NEEDED,
    val error: String? = null,
)
