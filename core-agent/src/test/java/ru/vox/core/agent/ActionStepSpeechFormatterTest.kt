package ru.vox.core.agent

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionStepSpeechFormatterTest {

    @Test
    fun stripsTechnicalNoise() {
        val raw = "Клик pkg=org.telegram.messenger id=12 nodes=3 bounds=[10,20,30,40]"
        val spoken = ActionStepSpeechFormatter.forSpeech(raw)
        assertFalse(spoken.contains("pkg="))
        assertFalse(spoken.contains("id="))
        assertFalse(spoken.contains("nodes="))
        assertFalse(spoken.contains("bounds="))
        assertFalse(spoken.contains("[10,20,30,40]"))
    }

    @Test
    fun humanPhrasesAreShortRussian() {
        assertTrue(ActionStepSpeechFormatter.openApp("Telegram").contains("Открываю"))
        assertTrue(ActionStepSpeechFormatter.findChat("Мама").contains("Мама"))
        assertTrue(ActionStepSpeechFormatter.typeMessage().contains("Ввожу"))
        assertTrue(ActionStepSpeechFormatter.pressSend().contains("Отправить"))
        assertTrue(ActionStepSpeechFormatter.goBack().contains("предыдущий"))
    }

    @Test
    fun fromToolUsesFormatterWithoutJsonNoise() {
        val spoken = ActionStepSpeechFormatter.fromTool(
            BuiltinTools.OPEN_APP,
            """{"package":"org.telegram.messenger"}""",
        )
        assertFalse(spoken.contains("{"))
        assertFalse(spoken.contains("package"))
        assertTrue(spoken.isNotBlank())
    }
}
