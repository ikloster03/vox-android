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
        assertNull(ClarificationChoiceMatcher.parseIndex("4", 3))
        assertNull(ClarificationChoiceMatcher.parseIndex("какая погода", 3))
    }

    @Test
    fun looksUnrelatedNewRequest_weather() {
        assertTrue(ClarificationChoiceMatcher.looksUnrelatedNewRequest("какая погода"))
        assertFalse(ClarificationChoiceMatcher.looksUnrelatedNewRequest("вторую"))
    }

    @Test
    fun matchOffered_uniqueTitle_evenWhenLooksLikeCommand() {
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
    fun matchOffered_ambiguousSharedWord_asksAgain() {
        val options = listOf(
            ClarificationChoiceOption("a", "Позвони маме"),
            ClarificationChoiceOption("b", "Позвони папе"),
        )
        assertEquals(
            ClarificationOfferMatch.Ambiguous,
            ClarificationChoiceMatcher.matchOffered("позвони", options),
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
        assertTrue(ClarificationChoiceMatcher.isWholePhraseCancel("стоп"))
        assertFalse(ClarificationChoiceMatcher.isWholePhraseCancel("у меня нет времени"))
        assertFalse(ClarificationChoiceMatcher.isWholePhraseCancel("не открывай дверь"))
    }

    @Test
    fun voiceConfirmationMatcher_stillCancelsSubstringForYesNo() {
        // #83 confirmations keep substring cancel; clarifications must not use this.
        assertEquals(
            VoiceConfirmationMatcher.Result.CANCEL,
            VoiceConfirmationMatcher.match("у меня нет времени"),
        )
    }
}
