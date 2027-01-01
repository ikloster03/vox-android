package ru.vox.assistant.data.scenarios

/**
 * Batch lifecycle for Explorer scenario runs (JVM-pure).
 */
enum class ScenarioBatchStatus {
    IDLE,
    RUNNING,
    COMPLETED,
    COMPLETED_WITH_ERRORS,
    CANCELLED,
    INTERRUPTED,
}

data class ScenarioBatchSkipped(
    val scenarioId: String,
    val categoryId: String,
    val packageName: String? = null,
    val reason: String,
)

data class ScenarioBatchSummary(
    val batchStatus: ScenarioBatchStatus,
    val results: List<ScenarioResult>,
    val startedAtMs: Long,
    val finishedAtMs: Long,
    val skipped: List<ScenarioBatchSkipped> = emptyList(),
    /** Detected ROM wire for this run. */
    val deviceProfile: String? = null,
    /** Anchor verified profile, always [ru.vox.assistant.data.scenarios.profile.DeviceRomProfile.VERIFIED_HYPER_OS]. */
    val verifiedProfile: String = ru.vox.assistant.data.scenarios.profile.DeviceRomProfile.VERIFIED_HYPER_OS,
    /** Packages still present in Recents after the final sweep. */
    val appsLeftOpen: List<String> = emptyList(),
    /** Run-created clock artifacts still present after the final clock check. */
    val clockLeftovers: List<String> = emptyList(),
    /** Vox versionName for the build that produced this report. */
    val voxVersion: String? = null,
    /** Vox versionCode for the build that produced this report. */
    val voxVersionCode: Int? = null,
) {
    val totalScenarios: Int get() = results.size
    val totalDurationMs: Long get() = (finishedAtMs - startedAtMs).coerceAtLeast(0L)

    companion object {
        fun aggregateStatus(
            results: List<ScenarioResult>,
            appsLeftOpen: List<String> = emptyList(),
            clockLeftovers: List<String> = emptyList(),
        ): ScenarioBatchStatus {
            val hasHardError = results.any {
                it.status == ScenarioRunStatus.FAILED ||
                    it.leftover != null ||
                    it.mediaCleanupFailed
            } || appsLeftOpen.isNotEmpty() || clockLeftovers.isNotEmpty()
            return if (hasHardError) {
                ScenarioBatchStatus.COMPLETED_WITH_ERRORS
            } else {
                ScenarioBatchStatus.COMPLETED
            }
        }
    }
}
