package ru.vox.assistant.data.scenarios

object ScenarioBatchCopy {
    fun progress(index: Int, total: Int, title: String, localeIsRu: Boolean): String =
        if (localeIsRu) "Сценарий $index из $total: $title" else "Scenario $index of $total: $title"

    fun doneBanner(summary: ScenarioBatchSummary, localeIsRu: Boolean): String {
        val passed = summary.results.count { it.status == ScenarioRunStatus.PASSED }
        val failed = summary.results.count { it.status == ScenarioRunStatus.FAILED }
        val unsupported = summary.results.count { it.status == ScenarioRunStatus.UNSUPPORTED }
        val skipped = summary.results.count { it.status == ScenarioRunStatus.SKIPPED } + summary.skipped.size
        val head = when (summary.batchStatus) {
            ScenarioBatchStatus.CANCELLED -> if (localeIsRu) "Сценарии остановлены" else "Scenarios stopped"
            ScenarioBatchStatus.INTERRUPTED -> if (localeIsRu) "Сценарии прерваны" else "Scenarios interrupted"
            else -> if (localeIsRu) "Сценарии завершены" else "Scenarios finished"
        }
        val counts = if (localeIsRu) {
            "успешно $passed, ошибок $failed, не поддерживается $unsupported, пропущено $skipped"
        } else {
            "passed $passed, failed $failed, unsupported $unsupported, skipped $skipped"
        }
        val leftovers = summary.results.mapNotNull { r ->
            r.leftover?.let { "${leftoverName(it, localeIsRu)} (${r.appLabel ?: r.packageName.orEmpty()})" }
        }.distinct()
        val tail = if (leftovers.isEmpty()) {
            ""
        } else if (localeIsRu) {
            ". Не удалось убрать: ${leftovers.joinToString(", ")}"
        } else {
            ". Could not clean up: ${leftovers.joinToString(", ")}"
        }
        return "$head: $counts$tail"
    }

    fun leftoverName(wire: String, ru: Boolean): String = when (wire) {
        "alarm" -> if (ru) "будильник «${BuiltinScenarioPacks.VOX_TEST_LABEL}»" else "«${BuiltinScenarioPacks.VOX_TEST_LABEL}» alarm"
        "world_city" -> if (ru) "город в мировых часах" else "world clock city"
        "task" -> if (ru) "тестовая задача" else "test task"
        "note" -> if (ru) "тестовая заметка" else "test note"
        "timer" -> if (ru) "таймер" else "timer"
        "stopwatch" -> if (ru) "секундомер" else "stopwatch"
        "media" -> if (ru) "воспроизведение" else "playback"
        else -> wire
    }
}
