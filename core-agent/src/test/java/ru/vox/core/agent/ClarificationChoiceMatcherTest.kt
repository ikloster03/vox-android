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
    fun unrelated_weatherIsNotAChoice() {
        assertTrue(ClarificationChoiceMatcher.looksUnrelatedNewRequest("какая погода"))
        assertFalse(ClarificationChoiceMatcher.looksUnrelatedNewRequest("вторую"))
    }
}
