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

enum class ScenarioArtifactKind(val wire: String, val removable: Boolean) {
    ALARM("alarm", true),
    WORLD_CITY("world_city", true),
    TASK("task", true),
    NOTE("note", true),
    TIMER("timer", false),
    STOPWATCH("stopwatch", false),
    MEDIA("media", false),
}

/** An artifact this run created. Deletes may only target these. */
data class ScenarioArtifact(
    val kind: ScenarioArtifactKind,
    val packageName: String,
    val label: String,
    val createdAtMs: Long,
    val timeHhMm: String? = null,
    /** Other time the same alarm may still show after an interrupted edit. */
    val alternateTimeHhMm: String? = null,
    val localId: Long? = null,
    val verified: Boolean = false,
    /**
     * Alarm fingerprints (`HH:mm|label`) present before create.
     * Cleanup may identify an unlabeled run card as the single new key at [timeHhMm].
     */
    val preCreateKeys: Set<String> = emptySet(),
)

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
    /** Artifact family this scenario creates or operates on. */
    val artifact: ScenarioArtifactKind? = null,
    /** Scenario that must create [artifact] earlier in the same run. */
    val requiresScenarioId: String? = null,
    /** Hidden helper that only runs as cleanup. */
    val cleanupOnly: Boolean = false,
    /** Natural-language request used to store a successful run in ActionMemory. */
    val recipeQueryRu: String? = null,
    val recipeQueryEn: String? = null,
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
    /** Artifact left behind when cleanup did not succeed. */
    val leftover: String? = null,
    /** Post-run media cleanup: yes|no|n/a */
    val mediaPaused: String = "n/a",
    val appClosed: String = "n/a",
    val pipLeft: String = "n/a",
    /** gone|paused|playing|n/a */
    val mediaNotification: String = "n/a",
    /** recents_dismiss|kill_bg|none */
    val closedVia: String = "none",
    val cleanupDetail: String? = null,
    val mediaCleanupFailed: Boolean = false,
    /** ROM wire, e.g. `HyperOS 3.0.303.0`. */
    val profile: String? = null,
    /** `oem_verified` | `oem_compatible_untested` | `generic`. */
    val strategy: String? = null,
    /** True when a non-verified profile failed a step that may need OEM calibration. */
    val needsCalibration: Boolean = false,
    /**
     * Privacy-safe machine diagnostics for non-passed scenarios (view ids, classes,
     * control states, clock state, tab counts). Never personal text.
     */
    val diag: String? = null,
)
