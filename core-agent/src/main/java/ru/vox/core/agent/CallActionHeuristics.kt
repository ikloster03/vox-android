package ru.vox.core.agent

/**
 * Heuristics for detecting device-action voice commands and hallucinated
 * "I'm doing it…" replies that were not backed by a real tool call.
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

    private val openAppRequestMarkers = listOf(
        "открой",
        "открыть",
        "запусти",
        "запустить",
        "открой приложение",
    )

    private val noteRequestMarkers = listOf(
        "запиши в заметк",
        "запиши в заметку",
        "запиши заметк",
        "создай заметк",
        "создать заметк",
        "сохрани в заметк",
        "сохрани заметк",
        "добавь в заметк",
        "в заметки",
        "в заметку",
        "заметку с текстом",
        "заметка:",
    )

    private val messageRequestMarkers = listOf(
        "напиши",
        "написать",
        "отправь",
        "отправить",
        "сообщение",
        "sms",
        "смс",
    )

    private val openAppClaimMarkers = listOf(
        "открыто",
        "открыты",
        "открыл",
        "открыла",
        "открываю",
        "запущено",
        "запустил",
        "запустила",
    )

    private val noteClaimMarkers = listOf(
        "в заметке теперь",
        "заметка создана",
        "заметку создал",
        "заметку создала",
        "создал заметк",
        "создала заметк",
        "записал",
        "записала",
        "записал в заметк",
        "сохранил в заметк",
        "сохранила в заметк",
        "заметки открыты",
        "заметки открыты.",
        "открыл заметк",
        "открыла заметк",
    )

    private val messageClaimMarkers = listOf(
        "отправил",
        "отправила",
        "отправлено",
        "сообщение отправлено",
        "написал",
        "написала",
        "требует подтверждения",
        "отправить маме",
        "отправить в telegram",
        "отправить в телеграм",
    )

    private val actionNarrationMarkers = listOf(
        "звоню",
        "открываю",
        "открыто",
        "открыты",
        "сделано",
        "набираю",
        "отправил",
        "отправила",
        "запомнил",
        "забыл",
        "записал",
        "записала",
        "в заметке теперь",
        "заметки открыты",
    )

    private val weatherRequestMarkers = listOf(
        "погода",
        "погоде",
        "погоду",
        "погодой",
        "weather",
        "температура",
        "температуру",
        "на улице",
        "прогноз",
    )

    private val timeRequestMarkers = listOf(
        "который час",
        "сколько времени",
        "сколько час",
        "какое время",
        "текущее время",
        "сколько сейчас времени",
        "какая дата",
        "какой сегодня день",
        "сегодня какое число",
        "what time",
        "current time",
    )

    private val alarmRequestMarkers = listOf(
        "будильник",
        "alarm",
    )

    private val timerRequestMarkers = listOf(
        "таймер",
        "timer",
        "секундомер",
        "stopwatch",
    )

    private val alarmToggleVerbs = listOf(
        "отмени",
        "отменить",
        "выключи",
        "выключить",
        "включи",
        "включить",
        "удали",
        "удалить",
        "disable",
        "enable",
        "cancel",
        "delete",
        "turn off",
        "turn on",
        "toggle",
    )

    private val volumeMediaRequestMarkers = listOf(
        "громкость",
        "громче",
        "тише",
        "без звука",
        "звук",
        "volume",
        "mute",
        "unmute",
        "pause",
        "play",
        "пауза",
        "воспроизвед",
        "следующий трек",
        "предыдущий трек",
        "next track",
        "previous track",
    )

    private val calendarRequestMarkers = listOf(
        "календар",
        "событие",
        "встречу",
        "встреча",
        "calendar",
        "meeting",
        "appointment",
    )

    private val contactsRequestMarkers = listOf(
        "контакт",
        "в контактах",
        "contact",
        "address book",
    )

    /**
     * Past-tense / status claims that an on-device action already happened or was verified.
     * Matched only together with [looksLikeDeviceActionRequest] in the orchestrator.
     */
    private val completionClaimMarkers = listOf(
        // RU status / past tense
        "отключён",
        "отключен",
        "отключена",
        "отключено",
        "отменён",
        "отменен",
        "отменена",
        "отменено",
        "включён",
        "включен",
        "включена",
        "включено",
        "поставлен",
        "поставлена",
        "поставлено",
        "поставил",
        "поставила",
        "удалён",
        "удален",
        "удалена",
        "удалено",
        "удалил",
        "удалила",
        "выполнил",
        "выполнила",
        "выполнено",
        "сделано",
        "готово",
        "в списке он теперь",
        "в списке она теперь",
        "в списке теперь",
        "уже отключ",
        "уже включ",
        "уже отмен",
        "уже поставлен",
        // EN
        "disabled",
        "cancelled",
        "canceled",
        "turned off",
        "turned on",
        "enabled",
        "deleted",
        "opened",
        "is now off",
        "is now on",
        "is now disabled",
        "is now enabled",
        "has been disabled",
        "has been cancelled",
        "has been canceled",
        "has been enabled",
        "has been deleted",
        "alarm is off",
        "alarm is on",
    )

    private val missingWeatherToolMarkers = listOf(
        "инструмента погоды нет",
        "инструмента погоды у меня нет",
        "такого инструмента у меня нет",
        "нет инструмента погоды",
        "погоду посмотреть не могу",
        "не могу узнать погоду",
        "не умею смотреть погоду",
    )

    private val missingTimeToolMarkers = listOf(
        "не знаю который час",
        "времени у меня нет",
        "не могу сказать время",
        "инструмента времени нет",
    )

    private val missingScreenAccessMarkers = listOf(
        "нет доступа к экрану",
        "доступа к экрану",
        "нет доступа к приложению",
        "доступа к приложению у меня нет",
        "не имею доступа к экрану",
        "не имею доступа к приложению",
        "не вижу экран",
        "не вижу приложение",
        "не могу посмотреть экран",
        "не могу посмотреть оставшееся",
        "экрана таймера у меня нет",
        "доступа к экрану таймера",
        "у меня нет доступа к экрану",
        "у меня нет доступа к приложению",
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
        return messageRequestMarkers.any { lower.contains(it) }
    }

    fun looksLikeOpenAppRequest(userText: String): Boolean {
        val lower = userText.lowercase().trim()
        if (lower.isEmpty()) return false
        return openAppRequestMarkers.any { lower.contains(it) }
    }

    fun looksLikeNoteRequest(userText: String): Boolean {
        val lower = userText.lowercase().trim()
        if (lower.isEmpty()) return false
        if (noteRequestMarkers.any { lower.contains(it) }) return true
        // «запиши …» / «сохрани …» with «заметк»
        if ((lower.contains("запиши") || lower.contains("сохрани") || lower.contains("создай")) &&
            lower.contains("заметк")
        ) {
            return true
        }
        return false
    }

    fun looksLikeUiActionRequest(userText: String): Boolean {
        val lower = userText.lowercase().trim()
        if (lower.isEmpty()) return false
        val markers = listOf(
            "нажми",
            "нажать",
            "кликни",
            "прокрути",
            "введи",
            "ввести текст",
            "тапни",
        )
        return markers.any { lower.contains(it) }
    }

    fun looksLikeWeatherRequest(userText: String): Boolean {
        val lower = userText.lowercase().trim()
        if (lower.isEmpty()) return false
        // Explicit «открой погоду» is open_app, not get_weather.
        if (looksLikeOpenAppRequest(lower) &&
            (lower.contains("погод") || lower.contains("weather"))
        ) {
            return false
        }
        return weatherRequestMarkers.any { lower.contains(it) }
    }

    fun looksLikeTimeRequest(userText: String): Boolean {
        val lower = userText.lowercase().trim()
        if (lower.isEmpty()) return false
        // Alarm/timer setup is not a “what time is it” question.
        if (looksLikeAlarmRequest(lower) || looksLikeTimerRequest(lower)) return false
        return timeRequestMarkers.any { lower.contains(it) }
    }

    fun looksLikeAlarmRequest(userText: String): Boolean {
        val lower = userText.lowercase().trim()
        if (lower.isEmpty()) return false
        if (lower.contains("будильник") || lower.contains("alarm")) return true
        return alarmRequestMarkers.any { lower.contains(it) }
    }

    fun looksLikeTimerRequest(userText: String): Boolean {
        val lower = userText.lowercase().trim()
        if (lower.isEmpty()) return false
        if (looksLikeAlarmRequest(lower)) return false
        return timerRequestMarkers.any { lower.contains(it) }
    }

    fun looksLikeAlarmOrTimerRequest(userText: String): Boolean =
        looksLikeAlarmRequest(userText) || looksLikeTimerRequest(userText)

    /** Cancel / disable / enable / delete an existing alarm (UI path, not set_alarm). */
    fun looksLikeAlarmToggleRequest(userText: String): Boolean {
        val lower = userText.lowercase().trim()
        if (!looksLikeAlarmRequest(lower)) return false
        return alarmToggleVerbs.any { lower.contains(it) }
    }

    fun looksLikeVolumeOrMediaRequest(userText: String): Boolean {
        val lower = userText.lowercase().trim()
        if (lower.isEmpty()) return false
        return volumeMediaRequestMarkers.any { lower.contains(it) }
    }

    fun looksLikeCalendarRequest(userText: String): Boolean {
        val lower = userText.lowercase().trim()
        if (lower.isEmpty()) return false
        val hasVerb = listOf(
            "создай",
            "создать",
            "добавь",
            "добавить",
            "удали",
            "удалить",
            "открой",
            "открыть",
            "перенеси",
            "create",
            "add",
            "delete",
            "open",
            "schedule",
        ).any { lower.contains(it) }
        return hasVerb && calendarRequestMarkers.any { lower.contains(it) }
    }

    fun looksLikeContactsRequest(userText: String): Boolean {
        val lower = userText.lowercase().trim()
        if (lower.isEmpty()) return false
        if (looksLikeDirectCallRequest(lower) || looksLikeTelegramCallRequest(lower)) return false
        val hasVerb = listOf(
            "найди",
            "найти",
            "открой",
            "открыть",
            "добавь",
            "добавить",
            "удали",
            "удалить",
            "find",
            "open",
            "add",
            "delete",
        ).any { lower.contains(it) }
        return hasVerb && contactsRequestMarkers.any { lower.contains(it) }
    }

    fun claimsMissingWeatherTool(assistantText: String): Boolean {
        val lower = assistantText.lowercase().trim()
        if (lower.isEmpty()) return false
        return missingWeatherToolMarkers.any { lower.contains(it) }
    }

    fun claimsMissingTimeTool(assistantText: String): Boolean {
        val lower = assistantText.lowercase().trim()
        if (lower.isEmpty()) return false
        return missingTimeToolMarkers.any { lower.contains(it) }
    }

    /**
     * Assistant falsely claims it cannot see the screen / app
     * (Accessibility is actually available; tools were not tried).
     */
    fun claimsMissingScreenAccess(assistantText: String): Boolean {
        val lower = assistantText.lowercase().trim()
        if (lower.isEmpty()) return false
        if (missingScreenAccessMarkers.any { lower.contains(it) }) return true
        val deniesAccess = lower.contains("нет доступа") ||
            lower.contains("не имею доступа") ||
            (lower.contains("доступа") && lower.contains("нет"))
        val aboutScreenOrApp = lower.contains("экран") ||
            lower.contains("приложен") ||
            lower.contains("таймер") ||
            lower.contains("будильник")
        val cannotLook = lower.contains("не могу посмотреть") ||
            lower.contains("не могу увидеть") ||
            lower.contains("не вижу")
        return (deniesAccess || cannotLook) && aboutScreenOrApp
    }

    /**
     * Any user request that requires a real device tool call
     * (open_app / create_note / call_* / send_telegram_message / ui_action /
     * weather / time / set_alarm / set_timer / volume / calendar / contacts).
     */
    /**
     * Downgrade-only: a device-action request that is still missing a slot, and
     * the model asked a question instead of acting. Never used to create success.
     */
    fun looksLikeMissingSlotClarification(userText: String, assistantText: String): Boolean {
        val reply = assistantText.trim()
        if (!reply.endsWith("?")) return false
        if (looksLikeTimeRequest(userText) || looksLikeWeatherRequest(userText)) return false
        val lower = userText.lowercase().trim()
        if (lower.isEmpty()) return false
        val sendLike = messageRequestMarkers.any { lower.contains(it) } ||
            looksLikeTelegramMessageRequest(userText)
        if (!sendLike) return false
        val stripped = (messageRequestMarkers + telegramMarkers + listOf("в", "to", "the")).fold(lower) { acc, marker ->
            acc.replace(marker, " ")
        }.replace(Regex("\\s+"), " ").trim()
        // «напиши сообщение» / «напиши в телеграм» — recipient or text still missing.
        return stripped.isEmpty() || stripped == "сообщение" || stripped == "message"
    }

    fun looksLikeDeviceActionRequest(userText: String): Boolean =
        looksLikeDirectCallRequest(userText) ||
            looksLikeTelegramCallRequest(userText) ||
            looksLikeTelegramMessageRequest(userText) ||
            looksLikeOpenAppRequest(userText) ||
            looksLikeNoteRequest(userText) ||
            looksLikeUiActionRequest(userText) ||
            looksLikeWeatherRequest(userText) ||
            looksLikeTimeRequest(userText) ||
            looksLikeAlarmOrTimerRequest(userText) ||
            looksLikeVolumeOrMediaRequest(userText) ||
            looksLikeCalendarRequest(userText) ||
            looksLikeContactsRequest(userText)

    /** Assistant claims it is placing a call right now. */
    fun claimsCallAction(assistantText: String): Boolean {
        val lower = assistantText.lowercase().trim()
        if (lower.isEmpty()) return false
        return callClaimMarkers.any { lower.contains(it) }
    }

    fun claimsOpenAppAction(assistantText: String): Boolean {
        val lower = assistantText.lowercase().trim()
        if (lower.isEmpty()) return false
        return openAppClaimMarkers.any { lower.contains(it) }
    }

    fun claimsNoteAction(assistantText: String): Boolean {
        val lower = assistantText.lowercase().trim()
        if (lower.isEmpty()) return false
        return noteClaimMarkers.any { lower.contains(it) }
    }

    fun claimsMessageAction(assistantText: String): Boolean {
        val lower = assistantText.lowercase().trim()
        if (lower.isEmpty()) return false
        return messageClaimMarkers.any { lower.contains(it) }
    }

    /**
     * Assistant narrates a completed device action (or embeds a fake `[tools_used: …]` tag)
     * without a real tool call — including status/completion claims copied from prior turns.
     */
    fun claimsDeviceAction(assistantText: String): Boolean {
        if (AssistantMetaTags.containsMetaTags(assistantText)) return true
        if (PseudoToolNarration.looksLikePseudoExecution(assistantText)) return true
        return claimsCallAction(assistantText) ||
            claimsOpenAppAction(assistantText) ||
            claimsNoteAction(assistantText) ||
            claimsMessageAction(assistantText) ||
            claimsCompletionOrStatus(assistantText)
    }

    /** Past-tense / verified-state wording that implies an on-device change already happened. */
    fun claimsCompletionOrStatus(assistantText: String): Boolean {
        val lower = assistantText.lowercase().trim()
        if (lower.isEmpty()) return false
        if (completionClaimMarkers.any { lower.contains(it) }) return true
        // «Готово.» / «Done.» as a whole reply after a device action request.
        if (lower == "готово" || lower == "готово." || lower == "done" || lower == "done.") {
            return true
        }
        return false
    }

    /**
     * True when a clarifying question is asked without claiming the action was done.
     * Used so legitimate «Какое время?» replies are not blocked by the zero-tool guard.
     */
    fun looksLikeClarifyingQuestion(assistantText: String): Boolean {
        val lower = assistantText.lowercase().trim()
        if (lower.isEmpty()) return false
        if (claimsCompletionOrStatus(lower)) return false
        if (PseudoToolNarration.looksLikePseudoExecution(assistantText)) return false
        val asks = lower.contains('?') ||
            lower.contains("какой") ||
            lower.contains("какое") ||
            lower.contains("какая") ||
            lower.contains("какие") ||
            lower.contains("уточн") ||
            lower.startsWith("what ") ||
            lower.startsWith("which ") ||
            lower.contains("please specify") ||
            lower.contains("укажите") ||
            lower.contains("скажите")
        return asks
    }

    /** Assistant claims done/sent/calling while tools reported incomplete work. */
    fun claimsPrematureCompletion(assistantText: String): Boolean {
        val lower = assistantText.lowercase().trim()
        if (lower.isEmpty()) return false
        return prematureDoneMarkers.any { lower.contains(it) } ||
            claimsNoteAction(lower) ||
            claimsOpenAppAction(lower)
    }

    /** Tool output says the action is not finished yet (UI follow-up required). */
    fun toolOutputNeedsFollowup(toolOutput: String): Boolean {
        val lower = toolOutput.lowercase()
        return lower.contains("продолжи шаги") ||
            lower.contains("продолжи через") ||
            lower.contains("продолжаю через экран") ||
            lower.contains("ещё не начат") ||
            lower.contains("не удалось отправить автоматически") ||
            lower.contains("отправка не подтверждена") ||
            lower.contains("пока заметка реально не сохранена") ||
            lower.contains("не говори «готово»") ||
            lower.contains("не говори \"готово\"")
    }

    /** Past assistant replies that narrate device actions (legacy helper). */
    fun looksLikeActionNarration(assistantText: String): Boolean {
        val lower = assistantText.lowercase().trim()
        if (lower.isEmpty()) return false
        if (AssistantMetaTags.containsMetaTags(assistantText)) return true
        return actionNarrationMarkers.any { lower.contains(it) }
    }

    /**
     * Pick a corrective system reminder when the model returned `tools=[]`
     * but claimed a device action for [userText].
     */
    fun deviceActionToolReminder(userText: String, assistantText: String): String? {
        val hasMeta = AssistantMetaTags.containsMetaTags(assistantText)
        val hasPseudo = PseudoToolNarration.looksLikePseudoExecution(assistantText)
        val claims = claimsDeviceAction(assistantText)
        // Clarifying questions without any action/completion claim are legitimate — do not nudge.
        // Texts that ask confirmation instead of calling a tool still count as claims.
        if (
            looksLikeDeviceActionRequest(userText) &&
            looksLikeClarifyingQuestion(assistantText) &&
            !hasPseudo &&
            !hasMeta &&
            !claims
        ) {
            return null
        }
        return when {
            looksLikeTelegramCallRequest(userText) &&
                (claimsCallAction(assistantText) || hasMeta || claims) ->
                TELEGRAM_CALL_TOOL_REMINDER
            looksLikeDirectCallRequest(userText) &&
                (claimsCallAction(assistantText) || hasMeta || claims) ->
                CALL_TOOL_REMINDER
            looksLikeNoteRequest(userText) &&
                (claimsNoteAction(assistantText) || hasMeta || claims) ->
                CREATE_NOTE_TOOL_REMINDER
            looksLikeTelegramMessageRequest(userText) &&
                (claimsMessageAction(assistantText) || hasMeta || claims) ->
                SEND_TELEGRAM_TOOL_REMINDER
            looksLikeOpenAppRequest(userText) &&
                (claimsOpenAppAction(assistantText) || hasMeta || claims) ->
                OPEN_APP_TOOL_REMINDER
            looksLikeAlarmToggleRequest(userText) &&
                (hasPseudo || claims || hasMeta) ->
                ALARM_TOGGLE_TOOL_REMINDER
            looksLikeAlarmRequest(userText) &&
                (hasPseudo || claims || hasMeta) ->
                ALARM_TOOL_REMINDER
            looksLikeTimerRequest(userText) &&
                (hasPseudo || claims || hasMeta) ->
                TIMER_TOOL_REMINDER
            looksLikeWeatherRequest(userText) &&
                (claimsMissingWeatherTool(assistantText) || hasMeta || claimsOpenAppAction(assistantText)) ->
                WEATHER_TOOL_REMINDER
            looksLikeTimeRequest(userText) &&
                (claimsMissingTimeTool(assistantText) || hasMeta) ->
                TIME_TOOL_REMINDER
            hasPseudo ->
                PSEUDO_TOOL_CALL_REMINDER + " " + preferredToolHint(userText)
            hasMeta ->
                FAKE_TOOLS_USED_REMINDER + " " + preferredToolHint(userText)
            looksLikeDeviceActionRequest(userText) && claims ->
                ZERO_TOOL_DEVICE_ACTION_REMINDER + " " + preferredToolHint(userText)
            else -> null
        }
    }

    private fun preferredToolHint(userText: String): String = when {
        looksLikeTelegramCallRequest(userText) ->
            "Обязательно вызови call_telegram."
        looksLikeDirectCallRequest(userText) ->
            "Обязательно вызови call_contact."
        looksLikeNoteRequest(userText) ->
            "Обязательно вызови create_note (или open_app для «Заметки» + read_screen / ui_action)."
        looksLikeTelegramMessageRequest(userText) ->
            "Обязательно вызови send_telegram_message."
        looksLikeOpenAppRequest(userText) ->
            "Обязательно вызови open_app."
        looksLikeAlarmToggleRequest(userText) ->
            "Обязательно вызови open_app (Часы) + read_screen / ui_action."
        looksLikeAlarmRequest(userText) ->
            "Обязательно вызови set_alarm (hour + minute)."
        looksLikeTimerRequest(userText) ->
            "Обязательно вызови set_timer (length_seconds)."
        looksLikeWeatherRequest(userText) ->
            "Обязательно вызови get_weather."
        looksLikeTimeRequest(userText) ->
            "Обязательно вызови get_current_time."
        looksLikeVolumeOrMediaRequest(userText) ->
            "Обязательно вызови соответствующий media/volume tool или ui_action."
        looksLikeCalendarRequest(userText) ->
            "Обязательно вызови open_app / read_screen / ui_action для календаря."
        looksLikeContactsRequest(userText) ->
            "Обязательно вызови open_app / read_screen / ui_action для контактов."
        looksLikeUiActionRequest(userText) ->
            "Обязательно вызови read_screen и/или ui_action."
        else ->
            "Обязательно вызови нужный инструмент (set_alarm, set_timer, open_app, create_note, " +
                "call_contact, call_telegram, send_telegram_message, get_weather, get_current_time, " +
                "read_screen, ui_action)."
    }

    const val CALL_TOOL_REMINDER =
        "Ты не вызвал инструмент call_contact. Чтобы реально совершить звонок, " +
            "обязательно вызови call_contact сейчас."

    const val TELEGRAM_CALL_TOOL_REMINDER =
        "Это запрос на ГОЛОСОВОЙ звонок через Telegram. " +
            "Обязательно вызови call_telegram сейчас. " +
            "НИКОГДА не вызывай send_telegram_message для звонков."

    const val OPEN_APP_TOOL_REMINDER =
        "Ты не вызвал инструмент open_app. Текст вроде «Открыто» / «Заметки открыты» " +
            "НЕ открывает приложение. Обязательно вызови open_app сейчас."

    const val CREATE_NOTE_TOOL_REMINDER =
        "Ты не вызвал инструмент create_note. Фразы вроде «В заметке теперь» / " +
            "«Заметки открыты» и тег [tools_used: …] НЕ создают заметку. " +
            "Обязательно вызови create_note сейчас (title + body)."

    const val SEND_TELEGRAM_TOOL_REMINDER =
        "Ты не вызвал инструмент send_telegram_message. " +
            "Не спрашивай подтверждение текстом — у инструмента уже есть экран подтверждения. " +
            "Обязательно вызови send_telegram_message сейчас."

    const val WEATHER_TOOL_REMINDER =
        "Инструмент get_weather ЕСТЬ и зарегистрирован. " +
            "Не говори, что инструмента погоды нет, и не открывай приложение Погода. " +
            "Обязательно вызови get_weather сейчас (city опционален)."

    const val TIME_TOOL_REMINDER =
        "Не бери время из истории чата — оно устарело. " +
            "Обязательно вызови get_current_time сейчас и ответь по результату инструмента."

    const val ALARM_TOOL_REMINDER =
        "Для будильника ОБЯЗАТЕЛЬНО вызови set_alarm (hour 0–23, minute 0–59, " +
            "опционально message). Текст вроде «Открыто: Часы» / «click 27» НИЧЕГО не ставит. " +
            "Не имитируй tool calls обычным текстом."

    const val ALARM_TOGGLE_TOOL_REMINDER =
        "НА УСТРОЙСТВЕ НИЧЕГО НЕ ПРОИЗОШЛО: tools=[] — ни один инструмент не вызван. " +
            "Фразы вроде «отключён» / «в списке он теперь» НЕ меняют будильник. " +
            "Обязательно вызови open_app (Часы), затем read_screen / ui_action " +
            "(или другой реальный tool) через function calling."

    const val TIMER_TOOL_REMINDER =
        "Для таймера ОБЯЗАТЕЛЬНО вызови set_timer (length_seconds, опционально message). " +
            "Текст вроде «Открыто: Часы» / «click 27» НИЧЕГО не ставит. " +
            "Не имитируй tool calls обычным текстом."

    const val ZERO_TOOL_DEVICE_ACTION_REMINDER =
        "НА УСТРОЙСТВЕ НИЧЕГО НЕ ПРОИЗОШЛО: tools=[] — ни один инструмент не был вызван. " +
            "Нельзя утверждать, что действие выполнено или состояние проверено на экране. " +
            "Вызови реальный tool через function calling."

    const val PSEUDO_TOOL_CALL_REMINDER =
        "ЗАПРЕЩЕНО писать сырые команды (click 27, open_app, type …, «Открыто: …») " +
            "обычным текстом. tools=[] означает, что на устройстве НИЧЕГО не сделано. " +
            "Вызови реальный tool через function calling или честно скажи, что не можешь."

    const val SCREEN_ACCESS_TOOL_REMINDER =
        "У тебя ЕСТЬ доступ к экрану и приложениям через open_app, read_screen и ui_action " +
            "(Accessibility включён). Не говори, что доступа нет. " +
            "Открой нужное приложение по умолчанию (например Часы для таймера/будильника) " +
            "через open_app, затем read_screen, и ответь по факту с экрана."

    const val FAKE_TOOLS_USED_REMINDER =
        "ЗАПРЕЩЕНО писать [tools_used: …] или [past_action_completed …] в тексте ответа. " +
            "Эти теги не выполняют действий. tools=[] означает, что ничего на устройстве не сделано."

    const val GENERIC_ACTION_TOOL_REMINDER =
        "Ты описал действие на устройстве текстом без реального tool call (tools=[]). " +
            "Это галлюцинация: действие НЕ выполнено."

    const val INCOMPLETE_ACTION_REMINDER =
        "Инструмент сообщил, что действие ещё НЕ завершено. " +
            "Не говори «Готово», «Звоню», «Отправлено», «Заметки открыты». " +
            "Продолжи через read_screen / ui_action " +
            "или честно скажи пользователю, что не получилось."
}
