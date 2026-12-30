package ru.vox.assistant.ui.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanNoticeSpeechTest {

    @Test
    fun answerThenNotice_speaksAnswerFirstThenNotice() {
        val utterance = PlanNoticeSpeech.answerThenNotice(
            "Сейчас полдень.",
            "Задача не сохранена в план. Выполняю без записи.",
        )
        assertTrue(utterance.startsWith("Сейчас полдень."))
        assertTrue(utterance.endsWith("Задача не сохранена в план. Выполняю без записи."))
        assertEquals(
            "Сейчас полдень. Задача не сохранена в план. Выполняю без записи.",
            utterance,
        )
    }

    @Test
    fun answerThenNotice_withoutNotice_keepsAnswerOnly() {
        assertEquals("Готово.", PlanNoticeSpeech.answerThenNotice("Готово.", null))
    }
}
