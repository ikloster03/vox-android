package ru.vox.core.agent

import org.junit.Assert.assertFalse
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
        assertFalse(CallActionHeuristics.looksLikeTelegramMessageRequest("позвони жене через телеграм"))
    }

    @Test
    fun detectsCallClaims() {
        assertTrue(CallActionHeuristics.claimsCallAction("Звоню маме."))
        assertTrue(CallActionHeuristics.claimsCallAction("Набираю номер."))
        assertFalse(CallActionHeuristics.claimsCallAction("Контакт не найден."))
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
        assertFalse(CallActionHeuristics.toolOutputNeedsFollowup("Звоню в Telegram: Жена."))
    }
}
