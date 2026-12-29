package ru.vox.assistant.data.explorer

import kotlinx.serialization.Serializable

/**
 * Batch exploration lifecycle + per-app outcome models (JVM-pure).
 */
@Serializable
enum class ExplorerBatchStatus {
    IDLE,
    RUNNING,
    COMPLETED,
    COMPLETED_WITH_ERRORS,
    CANCELLED,
    INTERRUPTED,
}

@Serializable
enum class ExplorerBatchAppStatus {
    COMPLETED,
    BUDGET_REACHED,
    LOST_APP,
    NOTHING_TO_EXPLORE,
    FAILED,
    CANCELLED,
    INTERRUPTED,

    /** Legacy reports; treated as BUDGET_REACHED when aggregating. */
    @Deprecated("Use BUDGET_REACHED / LOST_APP / NOTHING_TO_EXPLORE")
    PARTIAL,

    /**
     * Legacy reports only — never emit. Map to FAILED (stall) or BUDGET_REACHED
     * (time) when reading old summaries.
     */
    @Deprecated("Removed: stall→FAILED, time→BUDGET_REACHED")
    TIMEOUT,
}

@Serializable
data class ExplorerBatchSkippedApp(
    val categoryId: String,
    val packageName: String? = null,
    /** Wire reason: vox_self, not_assigned, not_installed, not_launchable, … */
    val reason: String,
)

@Serializable
data class ExplorerBatchAppResult(
    val packageName: String,
    val appLabel: String,
    val categoryId: String,
    val status: ExplorerBatchAppStatus,
    val stepsTaken: Int = 0,
    /** Recovery Back / relaunch steps — not part of the exploration step budget. */
    val recoverySteps: Int = 0,
    val screensFound: Int = 0,
    val recipesFound: Int = 0,
    val durationMs: Long = 0L,
    val detail: String? = null,
    val settleAvgMs: Long = 0L,
    val recoveries: Int = 0,
)

@Serializable
data class ExplorerBatchSummary(
    val batchStatus: ExplorerBatchStatus,
    val results: List<ExplorerBatchAppResult>,
    val startedAtMs: Long,
    val finishedAtMs: Long,
    val skippedCount: Int = 0,
    val totalApps: Int = results.size,
    val skipped: List<ExplorerBatchSkippedApp> = emptyList(),
    val statusCounts: Map<String, Int> = emptyMap(),
) {
    val exploredCount: Int get() = results.size
    val totalDurationMs: Long get() = (finishedAtMs - startedAtMs).coerceAtLeast(0L)

    companion object {
        fun aggregateStatus(results: List<ExplorerBatchAppResult>): ExplorerBatchStatus {
            val hasHardError = results.any { isHardError(it.status) }
            return if (hasHardError) {
                ExplorerBatchStatus.COMPLETED_WITH_ERRORS
            } else {
                ExplorerBatchStatus.COMPLETED
            }
        }

        fun isHardError(status: ExplorerBatchAppStatus): Boolean = when (status) {
            ExplorerBatchAppStatus.FAILED,
            ExplorerBatchAppStatus.LOST_APP,
            -> true
            @Suppress("DEPRECATION")
            ExplorerBatchAppStatus.TIMEOUT -> true // legacy stall/timeout rows
            else -> false
        }

        fun countStatuses(results: List<ExplorerBatchAppResult>): Map<String, Int> =
            results.groupingBy { it.status.name }.eachCount()

        fun skipReasonWire(reason: ExplorerBatchQueueBuilder.SkipReason): String = when (reason) {
            ExplorerBatchQueueBuilder.SkipReason.VOX_BUILTIN -> "vox_self"
            ExplorerBatchQueueBuilder.SkipReason.UNASSIGNED -> "not_assigned"
            ExplorerBatchQueueBuilder.SkipReason.NOT_INSTALLED -> "not_installed"
            ExplorerBatchQueueBuilder.SkipReason.NOT_LAUNCHABLE -> "not_launchable"
            ExplorerBatchQueueBuilder.SkipReason.SENSITIVE -> "sensitive"
            ExplorerBatchQueueBuilder.SkipReason.DUPLICATE -> "duplicate"
        }
    }
}
