package ru.vox.assistant.data.scenarios

object ScenarioBatchCopy {
    fun doneBanner(summary: ScenarioBatchSummary, localeIsRu: Boolean): String {
        val passed = summary.results.count { it.status == ScenarioRunStatus.PASSED }
        val failed = summary.results.count { it.status == ScenarioRunStatus.FAILED }
        val skipped = summary.results.count {
            it.status == ScenarioRunStatus.SKIPPED || it.status == ScenarioRunStatus.UNSUPPORTED
        } + summary.skipped.size
        return if (localeIsRu) {
            "Сценарии: ${summary.batchStatus.name}. Успех $passed, сбой $failed, пропуск $skipped"
        } else {
            "Scenarios: ${summary.batchStatus.name}. Passed $passed, failed $failed, skipped $skipped"
        }
    }
}
