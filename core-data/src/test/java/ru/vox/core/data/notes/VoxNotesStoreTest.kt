package ru.vox.core.data.notes

import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoxNotesStoreTest {
    private val now = 1_700_000_000_000L
    private val store = InMemoryVoxNotesStore(clock = { now })

    @Test
    fun createNotebook_andNote_withFields() {
        runBlocking {
            val notebook = store.createNotebook("Работа")
            val note = store.createNote(
                title = "Встреча",
                content = "Пункт 1\n\nПункт 2",
                notebookId = notebook.id,
                preserveOriginalText = true,
            )
            assertEquals("Встреча", note.title)
            assertEquals("Пункт 1\n\nПункт 2", note.content)
            assertEquals(notebook.id, note.notebookId)
            assertEquals("Работа", note.notebookName)
            assertTrue(note.preserveOriginalText)
        }
    }

    @Test
    fun deleteNotebook_setsNoteNotebookNull() {
        runBlocking {
            val notebook = store.createNotebook("Дом")
            val note = store.createNote("Список", notebookId = notebook.id)
            assertTrue(store.deleteNotebook(notebook.id))
            val refreshed = store.getNote(note.id)!!
            assertNull(refreshed.notebookId)
            assertNull(refreshed.notebookName)
        }
    }

    @Test
    fun filter_byNotebookAndQuery() {
        runBlocking {
            val home = store.createNotebook("Дом")
            val work = store.createNotebook("Работа")
            store.createNote("Купить молоко", content = "список", notebookId = home.id)
            store.createNote("Молоко для офиса", notebookId = work.id)
            store.createNote("Другое", content = "хлеб", notebookId = home.id)

            val filtered = store.listNotes(
                NoteListFilter(notebookId = home.id, query = "молоко"),
            )
            assertEquals(1, filtered.size)
            assertEquals("Купить молоко", filtered[0].title)
        }
    }

    @Test
    fun updateNote_patchFields() {
        runBlocking {
            val notebook = store.createNotebook("A")
            val note = store.createNote("T1", content = "d")
            val updated = store.updateNote(
                note.id,
                NotePatch(
                    title = "T2",
                    content = OptionalNoteString("body"),
                    notebook = OptionalNotebookRef(notebook.id),
                    preserveOriginalText = OptionalBool(true),
                ),
            )!!
            assertEquals("T2", updated.title)
            assertEquals("body", updated.content)
            assertEquals(notebook.id, updated.notebookId)
            assertEquals("A", updated.notebookName)
            assertTrue(updated.preserveOriginalText)
        }
    }

    @Test
    fun searchNotes_returnsParagraphMatches() {
        runBlocking {
            store.createNote("План", content = "Введение\n\nБюджет на квартал")
            val matches = store.searchNotes("бюджет")
            assertTrue(matches.isNotEmpty())
            assertEquals(2, matches.first { it.paragraphIndex > 0 }.paragraphIndex)
        }
    }

    @Test
    fun findByTitle_andDelete() {
        runBlocking {
            store.createNote("Alpha")
            store.createNote("Alphabet soup")
            assertEquals("Alpha", store.findNoteByTitle("alpha")?.title)
            val id = store.findNoteByTitle("Alphabet")!!.id
            assertTrue(store.deleteNote(id))
            assertNull(store.getNote(id))
        }
    }

    @Test
    fun getOrCreateNotebook_caseInsensitive() {
        runBlocking {
            val a = store.createNotebook("Работа")
            val b = store.getOrCreateNotebook("работа")
            assertEquals(a.id, b.id)
        }
    }

    @Test
    fun txtExporter_writesSanitizedFile() {
        runBlocking {
            val note = store.createNote("Список / дел?", content = "one\ntwo")
            val dir = File.createTempFile("vox-notes", "dir").also {
                it.delete()
                it.mkdirs()
            }
            try {
                val file = NoteTxtExporter.writeTxt(dir, note)
                assertTrue(file.exists())
                assertTrue(file.name.endsWith(".txt"))
                assertFalse(file.name.contains("/"))
                val text = file.readText()
                assertTrue(text.contains("Список"))
                assertTrue(text.contains("one"))
                assertEquals("Список _ дел_.txt", NoteTxtExporter.sanitizeFileName("Список / дел?"))
            } finally {
                dir.deleteRecursively()
            }
        }
    }
}
