package ru.vox.assistant.data.explorer

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import ru.vox.core.debug.SelfCheckRedactor

/**
 * Formats and redacts a combined batch exploration report for sharing.
 * Only technical fields are exported: package ids, category slugs, statuses and counters.
 */
object ExplorerBatchSummaryFormatter {

    const val SHARED_SUBDIR = "shared_explorer_batch"

    fun format(summary: ExplorerBatchSummary, localeIsRu: Boolean = true): String {
        val sb = StringBuilder()
        sb.appendLine(
            if (localeIsRu) {
                "=== Отчёт пакетного исследования Vox ==="
            } else {
                "=== Vox batch explorer report ==="
            },
        )
        sb.appendLine("batch_status=${summary.batchStatus.name}")
        sb.appendLine("explored=${summary.exploredCount}/${summary.totalApps}")
        sb.appendLine("skipped=${summary.skippedCount}")
        sb.appendLine("duration_s=${seconds(summary.totalDurationMs)}")
        val counts = summary.statusCounts.ifEmpty {
            ExplorerBatchSummary.countStatuses(summary.results)
        }
        if (counts.isNotEmpty()) {
            sb.appendLine(
                "status_counts=" + counts.entries
                    .sortedBy { it.key }
                    .joinToString(",") { "${it.key}:${it.value}" },
            )
        }
        sb.appendLine("---")
        summary.results.forEachIndexed { index, item ->
            sb.appendLine(
                buildString {
                    append(index + 1).append(". ")
                    append("pkg=").append(sanitize(item.packageName, 120))
                    append(" category=").append(sanitize(item.categoryId, 40))
                    append(" status=").append(item.status.name)
                    append(" steps=").append(item.stepsTaken)
                    if (item.recoverySteps > 0) {
                        append(" recovery_steps=").append(item.recoverySteps)
                    }
                    append(" screens=").append(item.screensFound)
                    append(" recipes=").append(item.recipesFound)
                    append(" duration_s=").append(seconds(item.durationMs))
                    append(" settle_avg_ms=").append(item.settleAvgMs.coerceAtLeast(0L))
                    append(" recoveries=").append(item.recoveries.coerceAtLeast(0))
                    append(" media_paused=").append(sanitize(item.mediaPaused, 8))
                    append(" app_closed=").append(sanitize(item.appClosed, 8))
                    append(" closed_via=").append(sanitize(item.closedVia, 20))
                    append(" pip_left=").append(sanitize(item.pipLeft, 8))
                    append(" media_notification=").append(sanitize(item.mediaNotification, 12))
                    if (!item.cleanupDetail.isNullOrBlank()) {
                        append(" cleanup_detail=").append(sanitize(item.cleanupDetail, 120))
                    }
                    if (!item.detail.isNullOrBlank()) {
                        append(" detail=").append(sanitize(item.detail, 120))
                    }
                },
            )
        }
        if (summary.skipped.isNotEmpty()) {
            sb.appendLine("---")
            sb.appendLine(if (localeIsRu) "Пропущенные:" else "Skipped:")
            summary.skipped.forEachIndexed { index, skip ->
                sb.appendLine(
                    buildString {
                        append("S").append(index + 1).append(". ")
                        append("category=").append(sanitize(skip.categoryId, 40))
                        if (!skip.packageName.isNullOrBlank()) {
                            append(" pkg=").append(sanitize(skip.packageName, 120))
                        }
                        append(" reason=").append(sanitize(skip.reason, 40))
                    },
                )
            }
        }
        if (summary.results.any { it.status == ExplorerBatchAppStatus.BUDGET_REACHED }) {
            sb.appendLine("---")
            sb.appendLine(
                if (localeIsRu) {
                    "note=BUDGET_REACHED apps can be re-run with a larger step budget (30/60/100)"
                } else {
                    "note=BUDGET_REACHED apps can be re-run with a larger step budget (30/60/100)"
                },
            )
        }
        sb.appendLine("---")
        sb.appendLine(if (localeIsRu) "Конец отчёта" else "End of report")
        return sb.toString().trimEnd() + "\n"
    }

    fun redact(raw: String): String = SelfCheckRedactor.redact(raw)

    fun formatRedacted(summary: ExplorerBatchSummary, localeIsRu: Boolean = true): String =
        redact(format(summary, localeIsRu))

    fun fileName(nowMs: Long = System.currentTimeMillis()): String {
        val fmt = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
        fmt.timeZone = TimeZone.getDefault()
        return "vox-explorer-batch-${fmt.format(Date(nowMs))}.txt"
    }

    /** Seconds keep counters short enough that the phone redactor leaves them intact. */
    private fun seconds(ms: Long): Long = ms.coerceAtLeast(0L) / 1000L

    private fun sanitize(value: String, max: Int): String =
        value.trim().take(max).replace('\n', ' ').replace('\r', ' ')
}
