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

    @Test
    fun vetoesBeforeAssent_negatedConfirmPhrases() {
        val refusals = listOf(
            "нет, не делай",
            "не подтверждаю",
            "do not confirm",
            "don't confirm",
            "dont confirm",
            "не делай",
            "не согласен",
            "no",
            "No, thanks!",
            "don’t confirm",
            "please cancel",
            "пожалуйста, отмена",
            "я передумала",
        )
        for (phrase in refusals) {
            assertEquals(
                "expected CANCEL for '$phrase'",
                VoiceConfirmationMatcher.Result.CANCEL,
                VoiceConfirmationMatcher.match(phrase),
            )
        }
    }

    @Test
    fun mixedOrAmbiguousNeverConfirm() {
        val ambiguous = listOf(
            "да нет",
            "да, но нет",
            "да, не надо",
            "да, только не удаляй",
            "да, но сначала прочитай текст",
            "хорошо, я передумал",
            "выполни поиск в Telegram",
            "yes, do not confirm",
            "okay, no",
            "confirm another action",
            "ну не знаю",
            "отправь сообщение маме да",
            "скажи да маме",
            "может быть",
        )
        for (phrase in ambiguous) {
            assertEquals(
                "expected UNKNOWN for '$phrase'",
                VoiceConfirmationMatcher.Result.UNKNOWN,
                VoiceConfirmationMatcher.match(phrase),
            )
        }
    }

    @Test
    fun punctuationDoesNotBreakAnchoredAssentOrVeto() {
        assertEquals(
            VoiceConfirmationMatcher.Result.CONFIRM,
            VoiceConfirmationMatcher.match("Да, конечно!!!"),
        )
        assertEquals(
            VoiceConfirmationMatcher.Result.CANCEL,
            VoiceConfirmationMatcher.match("Нет, не делай…"),
        )
        assertEquals(
            VoiceConfirmationMatcher.Result.CANCEL,
            VoiceConfirmationMatcher.match("Не подтверждаю."),
        )
    }

    @Test
    fun ordinaryCommandContainingDa_isUnknown() {
        assertEquals(
            VoiceConfirmationMatcher.Result.UNKNOWN,
            VoiceConfirmationMatcher.match("добавь задачу купить молоко да завтра"),
        )
    }
}
