package ru.vox.core.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClarificationChoiceMatcherTest {

    @Test
    fun parseIndex_numberAndWord() {
        assertEquals(2, ClarificationChoiceMatcher.parseIndex("2", 3))
        assertEquals(2, ClarificationChoiceMatcher.parseIndex("вторую", 3))
        assertEquals(1, ClarificationChoiceMatcher.parseIndex("первую", 3))
        assertEquals(1, ClarificationChoiceMatcher.parseIndex("задачу первую", 3))
        assertNull(ClarificationChoiceMatcher.parseIndex("4", 3))
        assertNull(ClarificationChoiceMatcher.parseIndex("какая погода", 3))
    }

    @Test
    fun tokenize_cyrillicWithoutWordBoundaries() {
        assertEquals(listOf("продай", "шкаф"), ClarificationChoiceMatcher.tokenize("продай шкаф"))
        assertEquals(listOf("да"), ClarificationChoiceMatcher.tokenize("да"))
        assertEquals(listOf("не", "молоко"), ClarificationChoiceMatcher.tokenize("не молоко"))
    }

    @Test
    fun matchOffered_exactTitle_prefersShortOverLonger() {
        val options = listOf(
            ClarificationChoiceOption("short", "Молоко", "просто"),
            ClarificationChoiceOption("long", "Купить молоко", "магазин"),
        )
        assertEquals(
            ClarificationOfferMatch.Unique("short"),
            ClarificationChoiceMatcher.matchOffered("молоко", options),
        )
    }

    @Test
    fun matchOffered_identicalExactTitles_ambiguous() {
        val options = listOf(
            ClarificationChoiceOption("a", "Молоко", "1"),
            ClarificationChoiceOption("b", "Молоко", "2"),
        )
        assertEquals(
            ClarificationOfferMatch.Ambiguous,
            ClarificationChoiceMatcher.matchOffered("молоко", options),
        )
    }

    @Test
    fun matchOffered_da_doesNotSelectInsideProdat() {
        val options = listOf(
            ClarificationChoiceOption("a", "Продать шкаф"),
            ClarificationChoiceOption("b", "Купить шкаф"),
        )
        assertEquals(
            ClarificationOfferMatch.Ambiguous,
            ClarificationChoiceMatcher.matchOffered("да", options),
        )
        assertEquals(
            ClarificationOfferMatch.Ambiguous,
            ClarificationChoiceMatcher.matchOffered("а", options),
        )
        assertEquals(
            ClarificationOfferMatch.Ambiguous,
            ClarificationChoiceMatcher.matchOffered("ок", options),
        )
    }

    @Test
    fun matchOffered_sharedWord_ambiguous() {
        val options = listOf(
            ClarificationChoiceOption("a", "Продать шкаф"),
            ClarificationChoiceOption("b", "Купить шкаф"),
        )
        assertEquals(
            ClarificationOfferMatch.Ambiguous,
            ClarificationChoiceMatcher.matchOffered("шкаф", options),
        )
    }

    @Test
    fun matchOffered_negation_asksAgain_notNone() {
        val options = listOf(
            ClarificationChoiceOption("a", "Молоко"),
            ClarificationChoiceOption("b", "Билеты"),
        )
        assertEquals(
            ClarificationOfferMatch.Ambiguous,
            ClarificationChoiceMatcher.matchOffered("не молоко", options),
        )
        assertEquals(
            ClarificationOfferMatch.Ambiguous,
            ClarificationChoiceMatcher.matchOffered("кроме билеты", options),
        )
    }

    @Test
    fun matchOffered_exactNegatedTitle_beforeHasNegation() {
        val options = listOf(
            ClarificationChoiceOption("a", "Не забыть позвонить врачу"),
            ClarificationChoiceOption("b", "Не забыть купить молоко"),
        )
        assertEquals(
            ClarificationOfferMatch.Unique("a"),
            ClarificationChoiceMatcher.matchOffered("Не забыть позвонить врачу", options),
        )
    }

    @Test
    fun matchOffered_nonExactNegation_asksAgain() {
        val options = listOf(
            ClarificationChoiceOption("a", "Позвонить маме"),
            ClarificationChoiceOption("b", "Позвонить папе"),
        )
        assertEquals(
            ClarificationOfferMatch.Ambiguous,
            ClarificationChoiceMatcher.matchOffered("не позвонить маме", options),
        )
    }

    @Test
    fun matchOffered_verbForm_uniqueRestMatch() {
        val options = listOf(
            ClarificationChoiceOption("a", "Позвонить маме", "телефон"),
            ClarificationChoiceOption("b", "Позвонить папе", "работа"),
        )
        assertEquals(
            ClarificationOfferMatch.Unique("a"),
            ClarificationChoiceMatcher.matchOffered("позвони маме", options),
        )
    }

    @Test
    fun matchOffered_verbForm_ambiguousRest_asksAgain() {
        val options = listOf(
            ClarificationChoiceOption("a", "Позвонить маме"),
            ClarificationChoiceOption("b", "Позвонить папе"),
        )
        assertEquals(
            ClarificationOfferMatch.Ambiguous,
            ClarificationChoiceMatcher.matchOffered("позвони", options),
        )
        assertEquals(
            ClarificationOfferMatch.Ambiguous,
            ClarificationChoiceMatcher.matchOffered("позвони маме и открой браузер", options),
        )
    }

    @Test
    fun matchOffered_unrelatedCommand_noVerbOverlap_isNone() {
        val options = listOf(
            ClarificationChoiceOption("a", "Позвонить маме"),
            ClarificationChoiceOption("b", "Позвонить папе"),
        )
        assertEquals(
            ClarificationOfferMatch.None,
            ClarificationChoiceMatcher.matchOffered("открой калькулятор", options),
        )
    }

    @Test
    fun matchOffered_uniqueTitle_sameFormCommandTitleOk() {
        val options = listOf(
            ClarificationChoiceOption("a", "Позвони маме", "телефон"),
            ClarificationChoiceOption("b", "Позвони папе", "работа"),
        )
        assertEquals(
            ClarificationOfferMatch.Unique("a"),
            ClarificationChoiceMatcher.matchOffered("позвони маме", options),
        )
    }

    @Test
    fun sameVerbForm_explicitMap() {
        assertTrue(ClarificationChoiceMatcher.sameVerbForm("позвони", "позвонить"))
        assertTrue(ClarificationChoiceMatcher.sameVerbForm("открой", "открыть"))
        assertFalse(ClarificationChoiceMatcher.sameVerbForm("позвони", "открой"))
    }

    @Test
    fun matchOffered_statusLabel_uniquePaused() {
        val options = listOf(
            ClarificationChoiceOption("a", "Купить молоко", "магазин", "на паузе"),
            ClarificationChoiceOption("b", "Купить молоко", "онлайн", "запланирована"),
        )
        assertEquals(
            ClarificationOfferMatch.Unique("a"),
            ClarificationChoiceMatcher.matchOffered("та, что на паузе", options),
        )
    }

    @Test
    fun isWholePhraseCancel_exactOnly() {
        assertTrue(ClarificationChoiceMatcher.isWholePhraseCancel("нет"))
        assertTrue(ClarificationChoiceMatcher.isWholePhraseCancel("отмена"))
        assertFalse(ClarificationChoiceMatcher.isWholePhraseCancel("у меня нет времени"))
    }

    @Test
    fun voiceConfirmationMatcher_stillCancelsSubstringForYesNo() {
        assertEquals(
            VoiceConfirmationMatcher.Result.CANCEL,
            VoiceConfirmationMatcher.match("у меня нет времени"),
        )
    }

    @Test
    fun unrelatedQuestionContainingShortTitle_doesNotSelect() {
        val options = listOf(
            ClarificationChoiceOption("a", "Погода"),
            ClarificationChoiceOption("b", "Прогноз", "погода завтра"),
        )
        assertEquals(
            ClarificationOfferMatch.None,
            ClarificationChoiceMatcher.matchOffered("какая погода", options),
        )
        assertEquals(
            ClarificationOfferMatch.Unique("b"),
            ClarificationChoiceMatcher.matchOffered("завтра", options),
        )
    }

    @Test
    fun looksUnrelatedNewRequest_weather() {
        assertTrue(ClarificationChoiceMatcher.looksUnrelatedNewRequest("какая погода"))
        assertFalse(ClarificationChoiceMatcher.looksUnrelatedNewRequest("вторую"))
    }
}
