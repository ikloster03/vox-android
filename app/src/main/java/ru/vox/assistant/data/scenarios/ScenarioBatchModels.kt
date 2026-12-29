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
) {
    val totalScenarios: Int get() = results.size
    val totalDurationMs: Long get() = (finishedAtMs - startedAtMs).coerceAtLeast(0L)

    companion object {
        fun aggregateStatus(results: List<ScenarioResult>): ScenarioBatchStatus {
            val hasHardError = results.any {
                it.status == ScenarioRunStatus.FAILED ||
                    it.leftover != null ||
                    it.mediaCleanupFailed
            }
            return if (hasHardError) {
                ScenarioBatchStatus.COMPLETED_WITH_ERRORS
            } else {
                ScenarioBatchStatus.COMPLETED
            }
        }
    }
}
