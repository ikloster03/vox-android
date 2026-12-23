package ru.vox.core.agent

/** Localized honest finalization when [StallDetector] trips. */
object StallFinalizer {
    fun format(
        locale: AgentLocale,
        stall: StallDetector.Stall,
        goal: String?,
        completionCriteria: String?,
        visionEnabled: Boolean = false,
        visionUsedThisTurn: Boolean = false,
    ): String {
        val goalPart = goal?.takeIf { it.isNotBlank() }
        val criteriaPart = completionCriteria?.takeIf { it.isNotBlank() }
        val visionHint = VisionFallbackGate.stallVisionHint(
            localeIsRu = locale == AgentLocale.RU,
            visionEnabled = visionEnabled,
            visionUsedThisTurn = visionUsedThisTurn,
        ).orEmpty()
        return when (locale) {
            AgentLocale.RU -> buildString {
                append("Цель не достигнута. ")
                if (goalPart != null) append("Цель была: «$goalPart». ")
                if (criteriaPart != null) append("Критерий завершения: «$criteriaPart». ")
                append("Застрял на шаге: ${stall.stuckOn}. ")
                append("Вероятная причина: ${localizeCause(locale, stall.likelyCause)}.")
                append(visionHint)
            }
            AgentLocale.EN -> buildString {
                append("The goal was NOT completed. ")
                if (goalPart != null) append("Goal was: “$goalPart”. ")
                if (criteriaPart != null) append("Completion criteria: “$criteriaPart”. ")
                append("Stuck on step: ${stall.stuckOn}. ")
                append("Likely cause: ${localizeCause(locale, stall.likelyCause)}.")
                append(visionHint)
            }
        }
    }

    private fun localizeCause(locale: AgentLocale, cause: String): String {
        if (locale == AgentLocale.EN) return cause
        return when {
            cause.contains("button not clickable", ignoreCase = true) ->
                "кнопка недоступна для нажатия или узел не найден / повторная ошибка"
            cause.contains("empty accessibility tree", ignoreCase = true) ->
                "пустое дерево доступности"
            cause.contains("screen did not change", ignoreCase = true) ||
                cause.contains("did not respond", ignoreCase = true) ->
                "экран не изменился после клика/прокрутки"
            cause.contains("missing permission", ignoreCase = true) ->
                "нет разрешения или повторная ошибка ui_action"
            cause.contains("repeated identical", ignoreCase = true) ->
                "повтор одного и того же вызова без прогресса"
            else -> cause
        }
    }
}
