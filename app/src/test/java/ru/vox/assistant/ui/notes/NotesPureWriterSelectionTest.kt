package ru.vox.assistant.ui.notes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ru.vox.core.data.notes.NoteNotebook
import ru.vox.core.data.notes.VoxNote

class NotesPureWriterSelectionTest {
    private fun note(
        id: Long,
        title: String,
        content: String = "",
        notebookId: Long? = null,
        updatedAtMs: Long = id * 1000,
    ) = VoxNote(
        id = id,
        title = title,
        content = content,
        notebookId = notebookId,
        notebookName = null,
        preserveOriginalText = false,
        createdAtMs = updatedAtMs,
        updatedAtMs = updatedAtMs,
    )

    @Test
    fun filterNotes_byNotebookAndQuery() {
        val notes = listOf(
            note(1, "Alpha", "hello", notebookId = 10),
            note(2, "Beta", "meeting", notebookId = 10),
            note(3, "Gamma", "hello", notebookId = 20),
        )
        val filtered = NotesPureWriterSelection.filterNotes(
            notes,
            NotesNotebookFilter.Notebook(10),
            query = "meet",
        )
        assertEquals(listOf(2L), filtered.map { it.id })
    }

    @Test
    fun sortNotes_newestAndTitle() {
        val notes = listOf(
            note(1, "Charlie", updatedAtMs = 10),
            note(2, "alpha", updatedAtMs = 30),
            note(3, "Bravo", updatedAtMs = 20),
        )
        assertEquals(
            listOf(2L, 3L, 1L),
            NotesPureWriterSelection.sortNotes(notes, NotesDrawerSort.UpdatedNewest).map { it.id },
        )
        assertEquals(
            listOf(2L, 3L, 1L),
            NotesPureWriterSelection.sortNotes(notes, NotesDrawerSort.TitleAsc).map { it.id },
        )
    }

    @Test
    fun resolveActiveNoteId_prefersLastOpenedThenNewest() {
        val notes = listOf(
            note(1, "A", updatedAtMs = 10),
            note(2, "B", updatedAtMs = 50),
            note(3, "C", updatedAtMs = 40),
        )
        assertEquals(1L, NotesPureWriterSelection.resolveActiveNoteId(notes, lastOpenedId = 1L))
        assertEquals(2L, NotesPureWriterSelection.resolveActiveNoteId(notes, lastOpenedId = 99L))
        assertNull(NotesPureWriterSelection.resolveActiveNoteId(emptyList(), lastOpenedId = 1L))
    }

    @Test
    fun notebookLabel_andCounts() {
        val notebooks = listOf(NoteNotebook(5, "Work", 0L, 0))
        assertEquals(
            "All notes",
            NotesPureWriterSelection.notebookLabel(
                NotesNotebookFilter.All,
                notebooks,
                allLabel = "All notes",
            ),
        )
        assertEquals(
            "Work",
            NotesPureWriterSelection.notebookLabel(
                NotesNotebookFilter.Notebook(5),
                notebooks,
                allLabel = "All notes",
            ),
        )
        val notes = listOf(
            note(1, "A", notebookId = 5),
            note(2, "B", notebookId = 5),
            note(3, "C", notebookId = 7),
        )
        assertEquals(2, NotesPureWriterSelection.noteCountForNotebook(notes, 5))
    }

    @Test
    fun bodyPreview_twoLines() {
        val preview = NotesPureWriterSelection.bodyPreview("line1\n\nline2\nline3")
        assertEquals("line1\nline2", preview)
    }
}
