package ru.vox.core.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CallActionHeuristicsTest {

    @Test
    fun detectsDirectCallRequest() {
        assertTrue(CallActionHeuristics.looksLikeDirectCallRequest("Позвони маме"))
        assertTrue(CallActionHeuristics.looksLikeDirectCallRequest("набери папу"))
        assertFalse(CallActionHeuristics.looksLikeDirectCallRequest("позвони маме через telegram"))
        assertFalse(CallActionHeuristics.looksLikeDirectCallRequest("позвони маме в телеграм"))
        assertFalse(CallActionHeuristics.looksLikeDirectCallRequest("какая погода"))
    }

    @Test
    fun detectsTelegramCallVersusMessage() {
        assertTrue(CallActionHeuristics.looksLikeTelegramCallRequest("позвони жене через телеграм"))
        assertTrue(CallActionHeuristics.looksLikeTelegramCallRequest("Позвони маме в Telegram"))
        assertFalse(CallActionHeuristics.looksLikeTelegramCallRequest("напиши жене в телеграм привет"))
        assertTrue(CallActionHeuristics.looksLikeTelegramMessageRequest("напиши жене в телеграм привет"))
        assertTrue(CallActionHeuristics.looksLikeTelegramMessageRequest("отправить в Telegram в чат Мама привет"))
        assertFalse(CallActionHeuristics.looksLikeTelegramMessageRequest("позвони жене через телеграм"))
    }

    @Test
    fun telegramTextConfirmation_triggersToolReminder() {
        val assistant =
            "Отправка сообщения в Telegram требует подтверждения. Отправить маме «Привет Как дела»?"
        assertTrue(CallActionHeuristics.claimsMessageAction(assistant))
        assertEquals(
            CallActionHeuristics.SEND_TELEGRAM_TOOL_REMINDER,
            CallActionHeuristics.deviceActionToolReminder(
                "отправить в Telegram в чат Мама привет как дела",
                assistant,
            ),
        )
        assertTrue(CallActionHeuristics.SEND_TELEGRAM_TOOL_REMINDER.contains("подтверждение"))
    }

    @Test
    fun detectsCallClaims() {
        assertTrue(CallActionHeuristics.claimsCallAction("Звоню маме."))
        assertTrue(CallActionHeuristics.claimsCallAction("Набираю номер."))
        assertFalse(CallActionHeuristics.claimsCallAction("Контакт не найден."))
    }

    @Test
    fun detectsOpenAppAndNoteHallucinations() {
        assertTrue(CallActionHeuristics.looksLikeOpenAppRequest("открой заметки"))
        assertTrue(CallActionHeuristics.claimsOpenAppAction("Заметки открыты."))
        assertTrue(CallActionHeuristics.claimsDeviceAction("Заметки открыты. [tools_used: open_app]"))

        assertTrue(CallActionHeuristics.looksLikeNoteRequest("запиши в заметки привет всем"))
        assertTrue(CallActionHeuristics.looksLikeNoteRequest("создай заметку с текстом привет"))
        assertTrue(
            CallActionHeuristics.claimsNoteAction(
                "В заметке теперь: «Привет всем».",
            ),
        )
        assertTrue(
            CallActionHeuristics.claimsDeviceAction(
                "В заметке теперь: «Привет». [tools_used: read_screen, ui_action, read_screen]",
            ),
        )
    }

    @Test
    fun deviceActionToolReminderForNotesAndOpenApp() {
        assertEquals(
            CallActionHeuristics.OPEN_APP_TOOL_REMINDER,
            CallActionHeuristics.deviceActionToolReminder(
                "открой заметки",
                "Заметки открыты. [tools_used: open_app]",
            ),
        )
        assertEquals(
            CallActionHeuristics.CREATE_NOTE_TOOL_REMINDER,
            CallActionHeuristics.deviceActionToolReminder(
                "запиши в заметки привет",
                "В заметке теперь: «привет».",
            ),
        )
        assertNotNull(
            CallActionHeuristics.deviceActionToolReminder(
                "открой телеграм",
                "[tools_used: open_app]",
            ),
        )
    }

    @Test
    fun detectsPrematureCompletionAndFollowupToolOutput() {
        assertTrue(CallActionHeuristics.claimsPrematureCompletion("Готово: Сообщение отправлено"))
        assertTrue(CallActionHeuristics.claimsPrematureCompletion("Звоню жене."))
        assertTrue(
            CallActionHeuristics.toolOutputNeedsFollowup(
                "Telegram открыт, но звонок ещё не начат. Продолжи шаги: вызови read_screen",
            ),
        )
        assertTrue(
            CallActionHeuristics.toolOutputNeedsFollowup(
                "Открыт Telegram — продолжаю через экран. Не удалось отправить автоматически.",
            ),
        )
        assertTrue(
            CallActionHeuristics.toolOutputNeedsFollowup(
                "Открыто приложение заметок. Продолжи через read_screen / ui_action. " +
                    "Не говори «Готово», пока заметка реально не сохранена.",
            ),
        )
        assertFalse(CallActionHeuristics.toolOutputNeedsFollowup("Звоню в Telegram: Жена."))
    }

    @Test
    fun detectsWeatherAndTimeRequests() {
        assertTrue(CallActionHeuristics.looksLikeWeatherRequest("какая погода"))
        assertTrue(CallActionHeuristics.looksLikeWeatherRequest("погода в Москве"))
        assertFalse(CallActionHeuristics.looksLikeWeatherRequest("открой погоду"))
        assertTrue(CallActionHeuristics.looksLikeTimeRequest("который час"))
        assertTrue(CallActionHeuristics.looksLikeTimeRequest("сколько времени"))
        assertFalse(CallActionHeuristics.looksLikeTimeRequest("какая погода"))
        assertTrue(
            CallActionHeuristics.claimsMissingWeatherTool(
                "Погоду посмотреть не могу — такого инструмента у меня нет.",
            ),
        )
        assertEquals(
            CallActionHeuristics.WEATHER_TOOL_REMINDER,
            CallActionHeuristics.deviceActionToolReminder(
                "какая погода",
                "Инструмента погоды у меня нет",
            ),
        )
        assertEquals(
            CallActionHeuristics.TIME_TOOL_REMINDER,
            CallActionHeuristics.deviceActionToolReminder(
                "который час",
                "не могу сказать время",
            ),
        )
    }

    @Test
    fun detectsAlarmTimerAndPseudoToolNarration() {
        assertTrue(CallActionHeuristics.looksLikeAlarmRequest("Поставь будильник на 16:30"))
        assertTrue(CallActionHeuristics.looksLikeTimerRequest("поставь таймер на 5 минут"))
        assertTrue(CallActionHeuristics.looksLikeDeviceActionRequest("Поставь будильник на 16:30"))
        assertFalse(CallActionHeuristics.looksLikeTimeRequest("Поставь будильник на 16:30"))

        val pseudo = "Открыто: Часы\nclick 27\nclick 27\nclick 27."
        assertTrue(CallActionHeuristics.claimsDeviceAction(pseudo))
        assertEquals(
            CallActionHeuristics.ALARM_TOOL_REMINDER,
            CallActionHeuristics.deviceActionToolReminder(
                "Поставь будильник на 16:30",
                pseudo,
            ),
        )
        val genericPseudo = CallActionHeuristics.deviceActionToolReminder(
            "сделай что-нибудь",
            "click 27\nopen_app com.android.deskclock",
        )
        assertNotNull(genericPseudo)
        assertTrue(genericPseudo!!.startsWith(CallActionHeuristics.PSEUDO_TOOL_CALL_REMINDER))
    }

    @Test
    fun detectsCancelAlarmCompletionClaimWithoutPseudoTools() {
        val user = "Отмени будильник на 17:30"
        val assistant =
            "Будильник на 17:30 отключён — в списке он теперь «Отключено»."
        assertTrue(CallActionHeuristics.looksLikeDeviceActionRequest(user))
        assertTrue(CallActionHeuristics.looksLikeAlarmToggleRequest(user))
        assertTrue(CallActionHeuristics.claimsCompletionOrStatus(assistant))
        assertTrue(CallActionHeuristics.claimsDeviceAction(assistant))
        assertEquals(
            CallActionHeuristics.ALARM_TOGGLE_TOOL_REMINDER,
            CallActionHeuristics.deviceActionToolReminder(user, assistant),
        )
        assertTrue(
            CallActionHeuristics.claimsDeviceAction(
                "Alarm 17:30 is now off / disabled.",
            ),
        )
    }

    @Test
    fun clarifyingQuestionAndPureQaAreNotTreatedAsHallucinations() {
        assertTrue(
            CallActionHeuristics.looksLikeClarifyingQuestion(
                "Какое время будильника поставить?",
            ),
        )
        assertEquals(
            null,
            CallActionHeuristics.deviceActionToolReminder(
                "Поставь будильник",
                "Какое время будильника поставить?",
            ),
        )
        assertFalse(CallActionHeuristics.looksLikeDeviceActionRequest("Сколько будет 2+2?"))
        assertEquals(
            null,
            CallActionHeuristics.deviceActionToolReminder(
                "Сколько будет 2+2?",
                "4",
            ),
        )
    }

    @Test
    fun detectsFalseMissingScreenAccessClaims() {
        assertTrue(
            CallActionHeuristics.claimsMissingScreenAccess(
                "Не могу посмотреть оставшееся время — доступа к экрану таймера у меня нет.",
            ),
        )
        assertTrue(
            CallActionHeuristics.claimsMissingScreenAccess(
                "Нет доступа к приложению Часы.",
            ),
        )
        assertFalse(
            CallActionHeuristics.claimsMissingScreenAccess(
                "На таймере осталось 14 минут 37 секунд.",
            ),
        )
        assertTrue(CallActionHeuristics.SCREEN_ACCESS_TOOL_REMINDER.contains("open_app"))
        assertTrue(CallActionHeuristics.SCREEN_ACCESS_TOOL_REMINDER.contains("read_screen"))
    }
}
