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
    fun matchOffered_negation_neverResolves() {
        val options = listOf(
            ClarificationChoiceOption("a", "Молоко"),
            ClarificationChoiceOption("b", "Билеты"),
        )
        assertEquals(
            ClarificationOfferMatch.None,
            ClarificationChoiceMatcher.matchOffered("не молоко", options),
        )
        assertEquals(
            ClarificationOfferMatch.None,
            ClarificationChoiceMatcher.matchOffered("кроме билеты", options),
        )
    }

    @Test
    fun matchOffered_uniqueTitle_commandTitleOk() {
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
    fun matchOffered_longerCommandSentence_doesNotSelect() {
        val options = listOf(
            ClarificationChoiceOption("a", "Позвони маме"),
            ClarificationChoiceOption("b", "Позвони папе"),
        )
        assertEquals(
            ClarificationOfferMatch.None,
            ClarificationChoiceMatcher.matchOffered("позвони маме и открой браузер", options),
        )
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
    fun looksUnrelatedNewRequest_weather() {
        assertTrue(ClarificationChoiceMatcher.looksUnrelatedNewRequest("какая погода"))
        assertFalse(ClarificationChoiceMatcher.looksUnrelatedNewRequest("вторую"))
    }
}
