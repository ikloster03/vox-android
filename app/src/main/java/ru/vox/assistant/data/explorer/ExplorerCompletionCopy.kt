package ru.vox.assistant.data.explorer

import ru.vox.feature.a11y.explorer.ExplorationStatus

/**
 * Pure RU/EN completion copy for explorer UI banner + one-shot TTS.
 */
object ExplorerCompletionCopy {

    fun banner(
        appLabel: String,
        status: ExplorationStatus,
        screenCount: Int,
        localeIsRu: Boolean,
        cancelled: Boolean = false,
    ): String {
        val name = appLabel.ifBlank { "app" }
        return when {
            cancelled -> if (localeIsRu) {
                "Исследование «$name» остановлено"
            } else {
                "Exploration of \"$name\" stopped"
            }
            status == ExplorationStatus.COMPLETED -> if (localeIsRu) {
                "Исследование «$name» завершено: найдено $screenCount экранов"
            } else {
                "Exploration of \"$name\" complete: found $screenCount screens"
            }
            status == ExplorationStatus.BUDGET_REACHED ||
                @Suppress("DEPRECATION")
                status == ExplorationStatus.PARTIAL -> if (localeIsRu) {
                "Исследование «$name» достигло лимита шагов: найдено $screenCount экранов"
            } else {
                "Exploration of \"$name\" reached step budget: found $screenCount screens"
            }
            status == ExplorationStatus.LOST_APP -> if (localeIsRu) {
                "Исследование «$name» прервано: приложение потеряно"
            } else {
                "Exploration of \"$name\" stopped: app lost"
            }
            status == ExplorationStatus.NOTHING_TO_EXPLORE -> if (localeIsRu) {
                "Исследование «$name»: нечего исследовать"
            } else {
                "Exploration of \"$name\": nothing to explore"
            }
            else -> if (localeIsRu) {
                "Исследование «$name» не удалось"
            } else {
                "Exploration of \"$name\" failed"
            }
        }
    }

    fun tts(
        appLabel: String,
        status: ExplorationStatus,
        screenCount: Int,
        localeIsRu: Boolean,
        cancelled: Boolean = false,
    ): String {
        val name = appLabel.ifBlank { if (localeIsRu) "приложения" else "the app" }
        return when {
            cancelled -> if (localeIsRu) {
                "Исследование приложения $name остановлено"
            } else {
                "Exploration of $name stopped"
            }
            status == ExplorationStatus.COMPLETED -> if (localeIsRu) {
                "Исследование приложения $name завершено, найдено $screenCount экранов"
            } else {
                "Exploration of $name is complete, found $screenCount screens"
            }
            status == ExplorationStatus.BUDGET_REACHED ||
                @Suppress("DEPRECATION")
                status == ExplorationStatus.PARTIAL -> if (localeIsRu) {
                "Исследование приложения $name достигло лимита шагов, найдено $screenCount экранов"
            } else {
                "Exploration of $name reached the step budget, found $screenCount screens"
            }
            status == ExplorationStatus.LOST_APP -> if (localeIsRu) {
                "Исследование приложения $name прервано, приложение потеряно"
            } else {
                "Exploration of $name stopped, app lost"
            }
            status == ExplorationStatus.NOTHING_TO_EXPLORE -> if (localeIsRu) {
                "В приложении $name нечего исследовать"
            } else {
                "Nothing to explore in $name"
            }
            else -> if (localeIsRu) {
                "Исследование приложения $name не удалось"
            } else {
                "Exploration of $name failed"
            }
        }
    }

    fun exploringLabel(appLabel: String, localeIsRu: Boolean): String {
        val name = appLabel.ifBlank { if (localeIsRu) "приложение" else "app" }
        return if (localeIsRu) {
            "Исследую $name…"
        } else {
            "Exploring $name…"
        }
    }
}
