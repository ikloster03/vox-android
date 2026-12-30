package ru.vox.core.agent

/** Short localized fallback strings shown/spoken to the user from the agent loop. */
object AgentUserCopy {
    fun unknownTool(locale: AgentLocale): String = when (locale) {
        AgentLocale.RU -> "Неизвестный инструмент"
        AgentLocale.EN -> "Unknown tool"
    }

    fun cancelled(locale: AgentLocale): String = when (locale) {
        AgentLocale.RU -> "Отменено."
        AgentLocale.EN -> "Cancelled."
    }

    fun sayConfirmOrCancel(locale: AgentLocale): String = when (locale) {
        AgentLocale.RU -> "Скажите «подтверждаю» для подтверждения или «отмена»."
        AgentLocale.EN -> "Say “confirm” to confirm or “cancel”."
    }

    fun done(locale: AgentLocale): String = when (locale) {
        AgentLocale.RU -> "Готово."
        AgentLocale.EN -> "Done."
    }

    fun doneWith(locale: AgentLocale, detail: String): String = when (locale) {
        AgentLocale.RU -> "Готово: $detail"
        AgentLocale.EN -> "Done: $detail"
    }

    fun errorWith(locale: AgentLocale, detail: String): String = when (locale) {
        AgentLocale.RU -> "Ошибка: $detail"
        AgentLocale.EN -> "Error: $detail"
    }

    fun memoryHeader(locale: AgentLocale): String = when (locale) {
        AgentLocale.RU -> "Память о пользователе:"
        AgentLocale.EN -> "User memory:"
    }

    fun memoryEmpty(locale: AgentLocale): String = when (locale) {
        AgentLocale.RU -> "Сохранённых фактов о пользователе пока нет."
        AgentLocale.EN -> "No saved facts about the user yet."
    }

    fun confirmationPrompt(locale: AgentLocale, summary: String): String =
        when (locale) {
            AgentLocale.RU -> "Подтвердите действие: $summary"
            AgentLocale.EN -> "Confirm action: $summary"
        } + confirmHintSuffix(locale)

    fun confirmHintSuffix(locale: AgentLocale): String = when (locale) {
        AgentLocale.RU -> ". Скажите «подтверждаю» или «отмена»."
        AgentLocale.EN -> ". Say “confirm” or “cancel”."
    }

    fun noToolCalled(locale: AgentLocale): String = when (locale) {
        AgentLocale.RU ->
            "Не удалось выполнить действие: модель не вызвала инструменты " +
                "управления устройством. Попробуйте ещё раз."
        AgentLocale.EN ->
            "Couldn't complete the action: the model did not call any " +
                "device-control tools. Please try again."
    }

    fun continuationDeclined(locale: AgentLocale): String = when (locale) {
        AgentLocale.RU -> "Хорошо, останавливаюсь. Цель не была достигнута."
        AgentLocale.EN -> "Okay, stopping. The goal was not completed."
    }

    fun continuationResumeHint(
        locale: AgentLocale,
        originalInstruction: String,
        progressSummary: String,
        newBudget: Int,
    ): String = when (locale) {
        AgentLocale.RU ->
            "Пользователь подтвердил продолжение. Исходная задача: «$originalInstruction». " +
                "Прогресс: $progressSummary. Лимит шагов теперь $newBudget. " +
                "Продолжай с текущего экрана (сначала read_screen), не начинай задачу заново. " +
                "В финале явно подтверди, выполнен ли критерий завершения."
        AgentLocale.EN ->
            "User confirmed continuation. Original task: “$originalInstruction”. " +
                "Progress: $progressSummary. Step budget is now $newBudget. " +
                "Continue from the current screen (read_screen first); do not restart the task. " +
                "In the final reply explicitly confirm whether the completion criterion was met."
    }
}
