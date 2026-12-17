package ru.vox.core.agent

/**
 * Heuristics for detecting phone-call voice commands and hallucinated
 * "I'm calling…" replies that were not backed by a [BuiltinTools.CALL_CONTACT] tool call.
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

    private val callClaimMarkers = listOf(
        "звоню",
        "набираю",
        "уже звоню",
        "совершаю звонок",
        "начинаю звонок",
        "набираю номер",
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

    /** Assistant claims it is placing a call right now. */
    fun claimsCallAction(assistantText: String): Boolean {
        val lower = assistantText.lowercase().trim()
        if (lower.isEmpty()) return false
        return callClaimMarkers.any { lower.contains(it) }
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
}
