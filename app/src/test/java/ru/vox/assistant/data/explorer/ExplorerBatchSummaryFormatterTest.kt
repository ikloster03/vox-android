package ru.vox.assistant.data.explorer

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExplorerBatchSummaryFormatterTest {

    @Test
    fun format_includesPerAppFields() {
        val summary = ExplorerBatchSummary(
            batchStatus = ExplorerBatchStatus.COMPLETED,
            results = listOf(
                ExplorerBatchAppResult(
                    packageName = "org.telegram.messenger",
                    appLabel = "Telegram",
                    categoryId = "messenger",
                    status = ExplorerBatchAppStatus.COMPLETED,
                    stepsTaken = 12,
                    screensFound = 4,
                    recipesFound = 3,
                    durationMs = 45_000L,
                ),
            ),
            startedAtMs = 1_000L,
            finishedAtMs = 50_000L,
            skippedCount = 2,
        )
        val text = ExplorerBatchSummaryFormatter.format(summary, localeIsRu = true)
        assertTrue(text.contains("batch_status=COMPLETED"))
        assertTrue(text.contains("pkg=org.telegram.messenger"))
        assertTrue(text.contains("screens=4"))
        assertTrue(text.contains("recipes=3"))
        assertTrue(text.contains("skipped=2"))
    }

    @Test
    fun redact_removesEmailAndPhoneLike() {
        val summary = ExplorerBatchSummary(
            batchStatus = ExplorerBatchStatus.CANCELLED,
            results = listOf(
                ExplorerBatchAppResult(
                    packageName = "com.demo",
                    appLabel = "Demo",
                    categoryId = "mail",
                    status = ExplorerBatchAppStatus.BUDGET_REACHED,
                    detail = "user@example.com called +7 999 123-45-67",
                    settleAvgMs = 350,
                    recoveries = 1,
                ),
            ),
            startedAtMs = 0L,
            finishedAtMs = 10L,
            skipped = listOf(
                ExplorerBatchSkippedApp(
                    categoryId = "tasks",
                    packageName = "ru.vox.assistant",
                    reason = "vox_self",
                ),
            ),
            skippedCount = 1,
        )
        val redacted = ExplorerBatchSummaryFormatter.formatRedacted(summary, localeIsRu = false)
        assertFalse(redacted.contains("user@example.com"))
        assertTrue(redacted.contains("pkg=com.demo"))
        assertTrue(redacted.contains("batch_status=CANCELLED"))
    }

    @Test
    fun fileName_hasPrefix() {
        val name = ExplorerBatchSummaryFormatter.fileName(1_700_000_000_000L)
        assertTrue(name.startsWith("vox-explorer-batch-"))
        assertTrue(name.endsWith(".txt"))
    }
}
