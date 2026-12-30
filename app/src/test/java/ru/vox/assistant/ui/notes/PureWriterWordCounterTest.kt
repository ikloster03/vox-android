package ru.vox.assistant.ui.notes

import org.junit.Assert.assertEquals
import org.junit.Test

class PureWriterWordCounterTest {
    @Test
    fun countWords_basicLatin() {
        assertEquals(3, PureWriterWordCounter.countWords("hello brave world"))
        assertEquals(0, PureWriterWordCounter.countWords(""))
        assertEquals(0, PureWriterWordCounter.countWords("   ,,,  "))
    }

    @Test
    fun countWords_russianAndPunctuation() {
        assertEquals(4, PureWriterWordCounter.countWords("Привет, мир — это тест"))
    }

    @Test
    fun wordIndexAtCursor_insideSecondWord() {
        val text = "hello brave world"
        val cursor = text.indexOf("brave") + 2
        assertEquals(2, PureWriterWordCounter.wordIndexAtCursor(text, cursor))
        assertEquals(3, PureWriterWordCounter.countWords(text))
    }

    @Test
    fun wordIndexAtCursor_emptyAndEdges() {
        assertEquals(0, PureWriterWordCounter.wordIndexAtCursor("", 0))
        assertEquals(1, PureWriterWordCounter.wordIndexAtCursor("one", 0))
        assertEquals(1, PureWriterWordCounter.wordIndexAtCursor("one two", 3))
        assertEquals(2, PureWriterWordCounter.wordIndexAtCursor("one two", 4))
    }

    @Test
    fun formatCounter() {
        assertEquals("2/7", PureWriterWordCounter.formatCounter(2, 7))
        assertEquals("0/0", PureWriterWordCounter.formatCounter(0, 0))
    }
}
