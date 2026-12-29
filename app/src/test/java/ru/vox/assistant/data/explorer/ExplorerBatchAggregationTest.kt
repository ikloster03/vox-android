package ru.vox.assistant.data.explorer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExplorerBatchAggregationTest {

    @Test
    fun aggregateStatus_completedWhenNoHardErrors() {
        val results = listOf(
            app("com.a", ExplorerBatchAppStatus.COMPLETED),
            app("com.b", ExplorerBatchAppStatus.BUDGET_REACHED),
            app("com.c", ExplorerBatchAppStatus.NOTHING_TO_EXPLORE),
        )
        assertEquals(
            ExplorerBatchStatus.COMPLETED,
            ExplorerBatchSummary.aggregateStatus(results),
        )
    }

    @Test
    fun aggregateStatus_completedWithErrorsOnFailedOrLost() {
        val failed = listOf(
            app("com.a", ExplorerBatchAppStatus.COMPLETED),
            app("com.b", ExplorerBatchAppStatus.FAILED),
        )
        assertEquals(
            ExplorerBatchStatus.COMPLETED_WITH_ERRORS,
            ExplorerBatchSummary.aggregateStatus(failed),
        )
        val lost = listOf(app("com.x", ExplorerBatchAppStatus.LOST_APP))
        assertEquals(
            ExplorerBatchStatus.COMPLETED_WITH_ERRORS,
            ExplorerBatchSummary.aggregateStatus(lost),
        )
    }

    @Test
    fun skipReasonWire_mapsExpectedLabels() {
        assertEquals(
            "vox_self",
            ExplorerBatchSummary.skipReasonWire(ExplorerBatchQueueBuilder.SkipReason.VOX_BUILTIN),
        )
        assertEquals(
            "not_assigned",
            ExplorerBatchSummary.skipReasonWire(ExplorerBatchQueueBuilder.SkipReason.UNASSIGNED),
        )
        assertEquals(
            "not_installed",
            ExplorerBatchSummary.skipReasonWire(ExplorerBatchQueueBuilder.SkipReason.NOT_INSTALLED),
        )
        assertEquals(
            "not_launchable",
            ExplorerBatchSummary.skipReasonWire(ExplorerBatchQueueBuilder.SkipReason.NOT_LAUNCHABLE),
        )
    }

    @Test
    fun format_includesSkippedSettleRecoveriesAndStatusCounts() {
        val summary = ExplorerBatchReportFixtures.xiaomiHyperOsBatchReport()
        val text = ExplorerBatchSummaryFormatter.format(summary, localeIsRu = true)
        assertTrue(text.contains("batch_status=COMPLETED_WITH_ERRORS"))
        assertTrue(text.contains("status_counts="))
        assertTrue(text.contains("settle_avg_ms="))
        assertTrue(text.contains("recoveries="))
        assertTrue(text.contains("reason=vox_self") || text.contains("reason=not_assigned"))
        assertTrue(text.contains("BUDGET_REACHED"))
        assertTrue(text.contains("note=BUDGET_REACHED"))
        assertEquals(15, summary.exploredCount)
        assertTrue(summary.skippedCount >= 3)
    }

    @Test
    fun formatRedacted_keepsPackagesDropsSecrets() {
        val summary = ExplorerBatchSummary(
            batchStatus = ExplorerBatchStatus.COMPLETED_WITH_ERRORS,
            results = listOf(
                ExplorerBatchAppResult(
                    packageName = "com.android.deskclock",
                    appLabel = "Clock",
                    categoryId = "clock",
                    status = ExplorerBatchAppStatus.FAILED,
                    detail = "empty_target_snapshot user@example.com",
                    settleAvgMs = 0,
                    recoveries = 0,
                ),
            ),
            startedAtMs = 0L,
            finishedAtMs = 1_000L,
            skipped = listOf(
                ExplorerBatchSkippedApp(
                    categoryId = "tasks",
                    packageName = "ru.vox.assistant",
                    reason = "vox_self",
                ),
            ),
            skippedCount = 1,
            statusCounts = mapOf("FAILED" to 1),
        )
        val redacted = ExplorerBatchSummaryFormatter.formatRedacted(summary, localeIsRu = false)
        assertFalse(redacted.contains("user@example.com"))
        assertTrue(redacted.contains("pkg=com.android.deskclock"))
        assertTrue(redacted.contains("reason=vox_self"))
    }

    private fun app(pkg: String, status: ExplorerBatchAppStatus) = ExplorerBatchAppResult(
        packageName = pkg,
        appLabel = pkg,
        categoryId = "cat",
        status = status,
    )
}
