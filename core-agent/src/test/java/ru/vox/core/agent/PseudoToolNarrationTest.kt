package ru.vox.core.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PseudoToolNarrationTest {

    @Test
    fun detectsPoisonedAlarmCopy() {
        val text = "Открыто: Часы\nclick 27\nclick 27\nclick 27."
        assertTrue(PseudoToolNarration.looksLikePseudoExecution(text))
        assertTrue(PseudoToolNarration.containsRawUiCommands(text))
    }

    @Test
    fun detectsEnglishOpenedAndClick() {
        assertTrue(
            PseudoToolNarration.looksLikePseudoExecution("Opened: Clock\nclick 12"),
        )
        assertTrue(PseudoToolNarration.looksLikePseudoExecution("open_app com.android.deskclock"))
    }

    @Test
    fun naturalReplyIsNotPseudo() {
        assertFalse(PseudoToolNarration.looksLikePseudoExecution("Будильник на 16:30 поставлен."))
        assertFalse(PseudoToolNarration.looksLikePseudoExecution("Сейчас около двух."))
        assertFalse(PseudoToolNarration.containsRawUiCommands("Нажал кнопку Отправить."))
    }

    @Test
    fun sanitizeForChatRewritesRawCommands() {
        val out = PseudoToolNarration.sanitizeForChat(
            "Открыто: Часы\nclick 27\nclick 27.",
            AgentLocale.RU,
        )
        assertFalse(out.contains("click"))
        assertTrue(out.contains("Часы") || out.contains("шаги"))
    }

    @Test
    fun humanizeToolOutputHidesClickId() {
        assertEquals(
            "Нажал кнопку",
            PseudoToolNarration.humanizeToolOutput("click 27", AgentLocale.RU),
        )
        assertEquals(
            "Tapped a control",
            PseudoToolNarration.humanizeToolOutput("click 27", AgentLocale.EN),
        )
        assertEquals(
            "Открыто: Часы",
            PseudoToolNarration.humanizeToolOutput("Открыто: Часы", AgentLocale.RU),
        )
    }

    @Test
    fun detectsRawStepDumpWithErrorNodeRequired() {
        val glued =
            "Открыто: Часы error: node required Прокручиваю экран Нажимаю Включено Нажимаю Отключен насовсем"
        assertTrue(PseudoToolNarration.looksLikeRawStepDump(glued))
        assertTrue(PseudoToolNarration.isTechnicalToolNoise("error: node required"))
        val sanitized = PseudoToolNarration.sanitizeForChat(glued, AgentLocale.RU)
        assertFalse(sanitized.contains("error: node required"))
        assertFalse(sanitized.contains("Прокручиваю экран"))
        assertFalse(sanitized.contains("Нажимаю Включено"))
        assertTrue(sanitized.contains("Часы") || sanitized.contains("шаги") || sanitized.contains("устройстве"))
    }

    @Test
    fun humanizeDropsTechnicalErrors() {
        assertEquals("", PseudoToolNarration.humanizeToolOutput("error: node required", AgentLocale.RU))
    }

    @Test
    fun looksLikeRawJsonDump_detectsOpenUrlPayloadAndEmptyScreen() {
        val payload =
            """{"message":"Открыл https://yandex.ru/search/?text=курс+доллара в com.yandex.browser",""" +
                """"outcome":"sent","window_changed":false,"app_changed":false,"screen":[]}"""
        assertTrue(PseudoToolNarration.looksLikeRawJsonDump(payload))
        assertTrue(PseudoToolNarration.looksLikeRawJsonDump("[]"))
        assertTrue(PseudoToolNarration.containsToolResultJson("$payload []"))
        val human = PseudoToolNarration.humanizeToolOutput("$payload []", AgentLocale.RU)
        assertTrue(human.contains("Открыл"))
        assertFalse(human.contains("\"screen\""))
        assertFalse(human.contains("[]"))
        val chat = PseudoToolNarration.sanitizeForChat("$payload []", AgentLocale.RU)
        assertFalse(chat.contains("\"outcome\""))
        assertTrue(chat.contains("Открыл"))
    }
}
