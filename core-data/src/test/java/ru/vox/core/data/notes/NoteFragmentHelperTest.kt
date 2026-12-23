package ru.vox.core.data.notes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteFragmentHelperTest {

    @Test
    fun paragraphs_splitOnBlankLines() {
        val content = "Первый абзац.\n\nВторой абзац.\n\nТретий."
        val paras = NoteFragmentHelper.paragraphs(content)
        assertEquals(3, paras.size)
        assertEquals(1, paras[0].index)
        assertEquals("Первый абзац.", paras[0].text)
        assertEquals("Второй абзац.", paras[1].text)
        assertEquals("Третий.", paras[2].text)
    }

    @Test
    fun paragraphs_splitOnSingleNewlinesWhenNoBlank() {
        val content = "Line A\nLine B\nLine C"
        val paras = NoteFragmentHelper.paragraphs(content)
        assertEquals(3, paras.size)
        assertEquals("Line B", paras[1].text)
    }

    @Test
    fun readParagraph_byIndex() {
        val content = "A\n\nB\n\nC"
        assertEquals("B", NoteFragmentHelper.readParagraph(content, 2)?.text)
        assertNull(NoteFragmentHelper.readParagraph(content, 9))
    }

    @Test
    fun readRange_joinsParagraphs() {
        val content = "A\n\nB\n\nC"
        assertEquals("A\n\nB", NoteFragmentHelper.readRange(content, 1, 2))
    }

    @Test
    fun nextPrev_clamps() {
        val content = "A\n\nB\n\nC"
        assertEquals(2, NoteFragmentHelper.nextIndex(content, 1))
        assertEquals(3, NoteFragmentHelper.nextIndex(content, 3))
        assertEquals(1, NoteFragmentHelper.prevIndex(content, 1))
        assertEquals(2, NoteFragmentHelper.prevIndex(content, 3))
    }

    @Test
    fun findParagraphIndex_andSearch() {
        val content = "Введение\n\nБюджет на квартал\n\nИтоги"
        assertEquals(2, NoteFragmentHelper.findParagraphIndex(content, "бюджет"))
        val matches = NoteFragmentHelper.searchInContent(content, "бюджет", noteId = 7, noteTitle = "План")
        assertEquals(1, matches.size)
        assertEquals(2, matches[0].paragraphIndex)
        assertEquals(7L, matches[0].noteId)
        assertTrue(matches[0].snippet.contains("Бюджет", ignoreCase = true))
    }

    @Test
    fun appendPrependReplaceDelete() {
        var content = "A\n\nB"
        content = NoteFragmentHelper.append(content, "C")
        assertEquals("A\n\nB\n\nC", content)
        content = NoteFragmentHelper.prepend(content, "Z")
        assertEquals("Z\n\nA\n\nB\n\nC", content)
        content = NoteFragmentHelper.replaceParagraph(content, 2, "AA")
        assertEquals("Z\n\nAA\n\nB\n\nC", content)
        content = NoteFragmentHelper.deleteParagraph(content, 3)
        assertEquals("Z\n\nAA\n\nC", content)
    }

    @Test
    fun insertAtCursor_andAfterParagraph() {
        val content = "A\n\nB\n\nC"
        val inserted = NoteFragmentHelper.insertAtCursor(content, 2, "X")
        assertEquals("A\n\nX\n\nB\n\nC", inserted)
        val after = NoteFragmentHelper.insertAfterParagraph(content, 1, "Y")
        assertEquals("A\n\nY\n\nB\n\nC", after)
    }

    @Test
    fun replaceFragment_exactThenIgnoreCase() {
        val content = "Hello World"
        assertEquals("Hello Vox", NoteFragmentHelper.replaceFragment(content, "World", "Vox"))
        assertEquals("Hi World", NoteFragmentHelper.replaceFragment(content, "hello", "Hi"))
    }

    @Test
    fun insertAfterPhrase() {
        val content = "Intro. Body text."
        val out = NoteFragmentHelper.insertAfterPhrase(content, "Intro.", "Extra")
        assertTrue(out.startsWith("Intro.\n\nExtra"))
    }

    @Test
    fun sentences_splitOnPunctuation() {
        val s = NoteFragmentHelper.sentences("One. Two! Three?")
        assertEquals(listOf("One.", "Two!", "Three?"), s)
    }
}
