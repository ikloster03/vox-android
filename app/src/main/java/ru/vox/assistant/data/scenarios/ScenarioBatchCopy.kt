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
        val leftovers = (
            summary.results.mapNotNull { r ->
                r.leftover?.let { "${leftoverName(it, localeIsRu)} (${r.appLabel ?: r.packageName.orEmpty()})" }
            } + summary.clockLeftovers.map { leftoverName(it, localeIsRu) }
            ).distinct()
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
        "alarm", "alarm_enabled" ->
            if (ru) "будильник «${BuiltinScenarioPacks.VOX_TEST_LABEL}»" else "«${BuiltinScenarioPacks.VOX_TEST_LABEL}» alarm"
        "alarm_disabled" ->
            if (ru) "отключённый будильник «${BuiltinScenarioPacks.VOX_TEST_LABEL}»"
            else "disabled «${BuiltinScenarioPacks.VOX_TEST_LABEL}» alarm"
        "world_city" -> if (ru) "город в мировых часах" else "world clock city"
        "task" -> if (ru) "тестовая задача" else "test task"
        "note" -> if (ru) "тестовая заметка" else "test note"
        "timer" -> if (ru) "таймер" else "timer"
        "stopwatch" -> if (ru) "секундомер" else "stopwatch"
        "media" -> if (ru) "воспроизведение" else "playback"
        else -> wire
    }

    /** Short RU/EN hint for machine reason codes shown in the UI. */
    fun reasonHint(code: String, localeIsRu: Boolean): String? {
        val tokens = code.split(';', ',').map { it.trim() }.filter { it.isNotEmpty() }
        return when {
            "notification_access_off" in tokens -> if (localeIsRu) {
                "Возможная причина: у Vox нет доступа к уведомлениям"
            } else {
                "Possible cause: Vox has no notification access"
            }
            else -> null
        }
    }

    /** One short Russian warning naming remaining clock leftovers. */
    fun clockLeftoverWarning(leftovers: List<String>): String {
        val names = leftovers.map { leftoverName(it, ru = true) }.distinct()
        return when {
            names.isEmpty() -> "В Часах остались тестовые объекты."
            names.size == 1 -> "В Часах остался ${names.single()}."
            else -> "В Часах остались: ${names.joinToString(", ")}."
        }
    }
}
