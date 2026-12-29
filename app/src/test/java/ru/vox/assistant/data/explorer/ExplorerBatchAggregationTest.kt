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
    fun aggregateStatus_stallAsFailedFlipsBatchToErrors() {
        val results = listOf(
            app("com.ottai.seas", ExplorerBatchAppStatus.FAILED),
            app("com.ok", ExplorerBatchAppStatus.COMPLETED),
            app("com.budget", ExplorerBatchAppStatus.BUDGET_REACHED),
        )
        assertEquals(
            ExplorerBatchStatus.COMPLETED_WITH_ERRORS,
            ExplorerBatchSummary.aggregateStatus(results),
        )
        val counts = ExplorerBatchSummary.countStatuses(results)
        assertEquals(1, counts["FAILED"])
        assertFalse(counts.containsKey("TIMEOUT"))
    }

    @Test
    fun format_includesRecoveryStepsWhenPresent() {
        val summary = ExplorerBatchSummary(
            batchStatus = ExplorerBatchStatus.COMPLETED,
            results = listOf(
                ExplorerBatchAppResult(
                    packageName = "com.fitbit.FitbitMobile",
                    appLabel = "Fitbit",
                    categoryId = "health",
                    status = ExplorerBatchAppStatus.BUDGET_REACHED,
                    stepsTaken = 30,
                    recoverySteps = 2,
                    screensFound = 8,
                    recipesFound = 6,
                    detail = "step_budget_reached",
                    settleAvgMs = 455,
                    recoveries = 1,
                ),
            ),
            startedAtMs = 0L,
            finishedAtMs = 1_000L,
            statusCounts = mapOf("BUDGET_REACHED" to 1),
        )
        val text = ExplorerBatchSummaryFormatter.format(summary, localeIsRu = false)
        assertTrue(text.contains("steps=30"))
        assertTrue(text.contains("recovery_steps=2"))
        assertFalse(text.contains("TIMEOUT"))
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
