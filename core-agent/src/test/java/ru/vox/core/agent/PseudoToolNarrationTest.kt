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
}
