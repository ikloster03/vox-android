package ru.vox.assistant.data.explorer

/**
 * Pure RU/EN copy for batch explorer progress TTS and confirmation.
 */
object ExplorerBatchCopy {

    fun progressTts(
        indexOneBased: Int,
        total: Int,
        appLabel: String,
        localeIsRu: Boolean,
    ): String {
        val name = appLabel.ifBlank { if (localeIsRu) "приложение" else "app" }
        return if (localeIsRu) {
            "Исследую $indexOneBased из $total: $name"
        } else {
            "Exploring $indexOneBased of $total: $name"
        }
    }

    fun overlayLabel(
        indexOneBased: Int,
        total: Int,
        appLabel: String,
        localeIsRu: Boolean,
    ): String {
        val name = appLabel.ifBlank { if (localeIsRu) "приложение" else "app" }
        return if (localeIsRu) {
            "Исследую $indexOneBased/$total: $name…"
        } else {
            "Exploring $indexOneBased/$total: $name…"
        }
    }

    fun batchDoneTts(summary: ExplorerBatchSummary, localeIsRu: Boolean): String {
        val n = summary.exploredCount
        return when (summary.batchStatus) {
            ExplorerBatchStatus.CANCELLED -> if (localeIsRu) {
                "Пакетное исследование остановлено. Обработано $n приложений."
            } else {
                "Batch exploration stopped. Processed $n apps."
            }
            ExplorerBatchStatus.INTERRUPTED -> if (localeIsRu) {
                "Пакетное исследование прервано. Обработано $n приложений."
            } else {
                "Batch exploration interrupted. Processed $n apps."
            }
            ExplorerBatchStatus.COMPLETED_WITH_ERRORS -> if (localeIsRu) {
                "Пакетное исследование завершено с ошибками. Обработано $n приложений."
            } else {
                "Batch exploration finished with errors. Processed $n apps."
            }
            else -> if (localeIsRu) {
                "Пакетное исследование завершено. Обработано $n приложений."
            } else {
                "Batch exploration finished. Processed $n apps."
            }
        }
    }

    fun emptyQueueMessage(localeIsRu: Boolean): String =
        if (localeIsRu) {
            "Нет приложений по умолчанию для исследования. Назначьте их в настройках."
        } else {
            "No default apps to explore. Assign them in Settings."
        }
}
