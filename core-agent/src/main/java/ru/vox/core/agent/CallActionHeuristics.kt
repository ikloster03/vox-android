package ru.vox.core.agent

/**
 * Heuristics for detecting phone-call / Telegram-call voice commands and hallucinated
 * "I'm calling…" replies that were not backed by the matching tool call.
 */
object CallActionHeuristics {

    private val callRequestMarkers = listOf(
        "позвони",
        "позвонить",
        "набери",
        "набрать",
        "вызови",
        "вызвать",
        "звонок",
    )

    private val messengerMarkers = listOf(
        "telegram",
        "телеграм",
        "whatsapp",
        "ватсап",
        "вацап",
        "viber",
        "вайбер",
        "через ",
        " в телеграм",
        "в вотсап",
        "в ватсап",
    )

    private val telegramMarkers = listOf(
        "telegram",
        "телеграм",
        "телеграмм",
        "тг",
    )

    private val callClaimMarkers = listOf(
        "звоню",
        "набираю",
        "уже звоню",
        "совершаю звонок",
        "начинаю звонок",
        "набираю номер",
    )

    private val prematureDoneMarkers = listOf(
        "готово",
        "отправлено",
        "сообщение отправлено",
        "звоню",
        "звонок выполнен",
        "звонок начат",
    )

    private val actionNarrationMarkers = listOf(
        "звоню",
        "открываю",
        "открыто",
        "сделано",
        "набираю",
        "отправил",
        "отправила",
        "запомнил",
        "забыл",
    )

    /** Ordinary phone call request (not via a messenger). */
    fun looksLikeDirectCallRequest(userText: String): Boolean {
        val lower = userText.lowercase().trim()
        if (lower.isEmpty()) return false
        if (callRequestMarkers.none { lower.contains(it) }) return false
        if (messengerMarkers.any { lower.contains(it) }) return false
        return true
    }

    /** Voice/Telegram VoIP call request («позвони жене через телеграм»). */
    fun looksLikeTelegramCallRequest(userText: String): Boolean {
        val lower = userText.lowercase().trim()
        if (lower.isEmpty()) return false
        if (callRequestMarkers.none { lower.contains(it) }) return false
        return telegramMarkers.any { lower.contains(it) }
    }

    /** Text message request to Telegram (not a call). */
    fun looksLikeTelegramMessageRequest(userText: String): Boolean {
        val lower = userText.lowercase().trim()
        if (lower.isEmpty()) return false
        if (looksLikeTelegramCallRequest(lower)) return false
        if (telegramMarkers.none { lower.contains(it) }) return false
        val messageMarkers = listOf(
            "напиши",
            "написать",
            "отправь",
            "отправить",
            "сообщение",
            "sms",
            "смс",
        )
        return messageMarkers.any { lower.contains(it) }
    }

    /** Assistant claims it is placing a call right now. */
    fun claimsCallAction(assistantText: String): Boolean {
        val lower = assistantText.lowercase().trim()
        if (lower.isEmpty()) return false
        return callClaimMarkers.any { lower.contains(it) }
    }

    /** Assistant claims done/sent/calling while tools reported incomplete work. */
    fun claimsPrematureCompletion(assistantText: String): Boolean {
        val lower = assistantText.lowercase().trim()
        if (lower.isEmpty()) return false
        return prematureDoneMarkers.any { lower.contains(it) }
    }

    /** Tool output says the action is not finished yet (UI follow-up required). */
    fun toolOutputNeedsFollowup(toolOutput: String): Boolean {
        val lower = toolOutput.lowercase()
        return lower.contains("продолжи шаги") ||
            lower.contains("продолжаю через экран") ||
            lower.contains("ещё не начат") ||
            lower.contains("не удалось отправить автоматически") ||
            lower.contains("отправка не подтверждена")
    }

    /** Past assistant replies that narrate device actions (for history annotation). */
    fun looksLikeActionNarration(assistantText: String): Boolean {
        val lower = assistantText.lowercase().trim()
        if (lower.isEmpty()) return false
        return actionNarrationMarkers.any { lower.contains(it) }
    }

    const val CALL_TOOL_REMINDER =
        "Ты не вызвал инструмент call_contact. Чтобы реально совершить звонок, " +
            "обязательно вызови call_contact сейчас."

    const val TELEGRAM_CALL_TOOL_REMINDER =
        "Это запрос на ГОЛОСОВОЙ звонок через Telegram. " +
            "Обязательно вызови call_telegram сейчас. " +
            "НИКОГДА не вызывай send_telegram_message для звонков."

    const val INCOMPLETE_ACTION_REMINDER =
        "Инструмент сообщил, что действие ещё НЕ завершено. " +
            "Не говори «Готово», «Звоню», «Отправлено». Продолжи через read_screen / ui_action " +
            "или честно скажи пользователю, что не получилось."
}
