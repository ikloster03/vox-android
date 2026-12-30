package ru.vox.assistant.ui.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanNoticeSpeechTest {

    @Test
    fun answerThenNotice_speaksAnswerFirstThenNotice() {
        val utterance = PlanNoticeSpeech.answerThenNotice(
            "Сейчас полдень.",
            "Задача не сохранена в план.",
        )
        assertTrue(utterance.startsWith("Сейчас полдень."))
        assertTrue(utterance.endsWith("Задача не сохранена в план."))
        assertEquals(
            "Сейчас полдень. Задача не сохранена в план.",
            utterance,
        )
    }

    @Test
    fun noticeThenQuestion_speaksNoticeFirstThenQuestion() {
        val utterance = PlanNoticeSpeech.noticeThenQuestion(
            "Задача не сохранена в план.",
            "Отправить?",
        )
        assertTrue(utterance.startsWith("Задача не сохранена в план."))
        assertTrue(utterance.endsWith("Отправить?"))
        assertEquals(
            "Задача не сохранена в план. Отправить?",
            utterance,
        )
    }

    @Test
    fun answerThenNotice_withoutNotice_keepsAnswerOnly() {
        assertEquals("Готово.", PlanNoticeSpeech.answerThenNotice("Готово.", null))
    }
}
