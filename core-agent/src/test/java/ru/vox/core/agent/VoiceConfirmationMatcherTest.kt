package ru.vox.core.agent

import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceConfirmationMatcherTest {

    @Test
    fun confirmsSynonyms() {
        val phrases = listOf(
            "подтверждаю",
            "да",
            "ок",
            "хорошо",
            "выполни",
            "разрешаю",
            "согласен",
            "делай",
            "Подтверждаю!",
            "да, конечно",
            "confirm",
            "Confirm",
        )
        for (phrase in phrases) {
            assertEquals(
                "expected CONFIRM for '$phrase'",
                VoiceConfirmationMatcher.Result.CONFIRM,
                VoiceConfirmationMatcher.match(phrase),
            )
        }
    }

    @Test
    fun cancelsSynonyms() {
        val phrases = listOf(
            "отмена",
            "нет",
            "не надо",
            "стоп",
            "отбой",
            "отменить",
            "Отмена.",
            "cancel",
            "Cancel",
        )
        for (phrase in phrases) {
            assertEquals(
                "expected CANCEL for '$phrase'",
                VoiceConfirmationMatcher.Result.CANCEL,
                VoiceConfirmationMatcher.match(phrase),
            )
        }
    }

    @Test
    fun unknownStaysUnknown() {
        assertEquals(
            VoiceConfirmationMatcher.Result.UNKNOWN,
            VoiceConfirmationMatcher.match("сколько времени"),
        )
        assertEquals(
            VoiceConfirmationMatcher.Result.UNKNOWN,
            VoiceConfirmationMatcher.match(""),
        )
    }
}
