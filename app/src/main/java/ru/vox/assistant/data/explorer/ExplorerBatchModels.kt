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
    CANCELLED,
    INTERRUPTED,
}

@Serializable
enum class ExplorerBatchAppStatus {
    COMPLETED,
    PARTIAL,
    FAILED,
    TIMEOUT,
    CANCELLED,
    INTERRUPTED,
}

@Serializable
data class ExplorerBatchAppResult(
    val packageName: String,
    val appLabel: String,
    val categoryId: String,
    val status: ExplorerBatchAppStatus,
    val stepsTaken: Int = 0,
    val screensFound: Int = 0,
    val recipesFound: Int = 0,
    val durationMs: Long = 0L,
    val detail: String? = null,
)

@Serializable
data class ExplorerBatchSummary(
    val batchStatus: ExplorerBatchStatus,
    val results: List<ExplorerBatchAppResult>,
    val startedAtMs: Long,
    val finishedAtMs: Long,
    val skippedCount: Int = 0,
    val totalApps: Int = results.size,
) {
    val exploredCount: Int get() = results.size
    val totalDurationMs: Long get() = (finishedAtMs - startedAtMs).coerceAtLeast(0L)
}
