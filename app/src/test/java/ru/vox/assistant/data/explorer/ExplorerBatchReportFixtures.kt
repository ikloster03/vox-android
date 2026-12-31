package ru.vox.assistant.data.explorer

/**
 * Fixture shaped like the Xiaomi 17 / HyperOS device report for PR hardening.
 */
object ExplorerBatchReportFixtures {

    fun xiaomiHyperOsBatchReport(): ExplorerBatchSummary {
        val results = listOf(
            row("org.telegram.messenger.web", "messenger", ExplorerBatchAppStatus.LOST_APP, 15, 7, 4, 9_000, 420, 2, "recovery_exhausted"),
            row("com.android.mms", "sms", ExplorerBatchAppStatus.LOST_APP, 22, 11, 7, 13_000, 380, 2, "recovery_exhausted"),
            row("com.google.android.gm", "mail", ExplorerBatchAppStatus.LOST_APP, 24, 11, 11, 14_000, 400, 2, "recovery_exhausted"),
            row("com.android.contacts", "contacts", ExplorerBatchAppStatus.BUDGET_REACHED, 30, 13, 12, 17_000, 450, 1, "step_budget_reached", recoverySteps = 1),
            row("com.yandex.browser", "browser", ExplorerBatchAppStatus.BUDGET_REACHED, 30, 16, 11, 20_000, 480, 1, "step_budget_reached", recoverySteps = 1),
            row("com.google.android.calendar", "calendar", ExplorerBatchAppStatus.LOST_APP, 15, 4, 3, 10_000, 390, 2, "recovery_exhausted"),
            row("com.android.deskclock", "clock", ExplorerBatchAppStatus.FAILED, 0, 0, 0, 0, 0, 1, "empty_target_snapshot"),
            row("org.videolan.vlc", "player", ExplorerBatchAppStatus.LOST_APP, 14, 3, 2, 9_000, 410, 2, "recovery_exhausted"),
            row("ru.yandex.music", "music", ExplorerBatchAppStatus.LOST_APP, 8, 2, 1, 7_000, 360, 2, "recovery_exhausted"),
            row("com.google.android.youtube", "video", ExplorerBatchAppStatus.BUDGET_REACHED, 30, 10, 8, 17_000, 470, 0, "step_budget_reached"),
            row("de.ph1b.audiobook", "audiobook", ExplorerBatchAppStatus.BUDGET_REACHED, 30, 9, 7, 17_000, 460, 0, "step_budget_reached"),
            row("com.fitbit.FitbitMobile", "health", ExplorerBatchAppStatus.BUDGET_REACHED, 30, 8, 6, 18_000, 455, 1, "step_budget_reached", recoverySteps = 2),
            row("com.ottai.seas", "health", ExplorerBatchAppStatus.FAILED, 11, 3, 2, 15_000, 849, 2, "stall"),
            row("ru.yandex.weatherplugin", "weather", ExplorerBatchAppStatus.NOTHING_TO_EXPLORE, 0, 1, 0, 1_000, 280, 0, "no_actionable_nodes"),
            row("ru.yandex.yandexmaps", "maps", ExplorerBatchAppStatus.BUDGET_REACHED, 30, 12, 9, 43_000, 520, 1, "step_budget_reached", recoverySteps = 1),
        )
        val skipped = listOf(
            ExplorerBatchSkippedApp("tasks", "ru.vox.assistant", "vox_self"),
            ExplorerBatchSkippedApp("notes", "ru.vox.assistant", "vox_self"),
            ExplorerBatchSkippedApp("email_alt", null, "not_assigned"),
        )
        return ExplorerBatchSummary(
            batchStatus = ExplorerBatchSummary.aggregateStatus(results),
            results = results,
            startedAtMs = 1_000L,
            finishedAtMs = 1_000L + 211_000L,
            skippedCount = skipped.size,
            totalApps = results.size,
            skipped = skipped,
            statusCounts = ExplorerBatchSummary.countStatuses(results),
        )
    }

    private fun row(
        pkg: String,
        category: String,
        status: ExplorerBatchAppStatus,
        steps: Int,
        screens: Int,
        recipes: Int,
        durationMs: Long,
        settleAvgMs: Long,
        recoveries: Int,
        detail: String?,
        recoverySteps: Int = 0,
    ) = ExplorerBatchAppResult(
        packageName = pkg,
        appLabel = pkg.substringAfterLast('.'),
        categoryId = category,
        status = status,
        stepsTaken = steps,
        recoverySteps = recoverySteps,
        screensFound = screens,
        recipesFound = recipes,
        durationMs = durationMs,
        detail = detail,
        settleAvgMs = settleAvgMs,
        recoveries = recoveries,
    )
}
