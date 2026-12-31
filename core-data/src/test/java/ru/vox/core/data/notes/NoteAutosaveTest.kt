package ru.vox.core.data.notes

import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.core.data.storage.StorageDispatchers

@OptIn(ExperimentalCoroutinesApi::class)
class NoteAutosaveTest {
    @Test
    fun typingDuringSlowInsertKeepsOneNoteAndTheLatestText() = runTest {
        val db = InMemoryVoxNotesStore()
        val slow = object : VoxNotesStore by db {
            override suspend fun createNote(
                title: String,
                content: String?,
                notebookId: Long?,
                preserveOriginalText: Boolean,
            ): VoxNote {
                delay(800)
                return db.createNote(title, content, notebookId, preserveOriginalText)
            }
        }
        val saves =
            NoteAutosave(slow, this, StorageDispatchers(StandardTestDispatcher(testScheduler)))
        val draft = saves.open(null)
        draft.edit(NoteAutosave.Text("First", "a", false))
        advanceTimeBy(500)
        draft.edit(NoteAutosave.Text("First", "ab", false))
        draft.edit(NoteAutosave.Text("Final", "abc", true))
        assertSame(draft, saves.open(null))
        advanceUntilIdle()
        val saved = db.notes.value.single()
        assertEquals("Final", saved.title)
        assertEquals("abc", saved.content)
        assertTrue(saved.preserveOriginalText)
        assertFalse(draft.isPending)
    }

    @Test
    fun switchingNotesWithinDebounceKeepsBothEdits() = runTest {
        val db = InMemoryVoxNotesStore()
        val first = db.createNote("One")
        val second = db.createNote("Two")
        val saves =
            NoteAutosave(db, this, StorageDispatchers(StandardTestDispatcher(testScheduler)))
        val a = saves.open(first)
        a.edit(a.text.copy(body = "A"))
        val b = saves.open(second)
        b.edit(b.text.copy(body = "B"))
        assertSame(a, saves.open(first))
        advanceUntilIdle()
        assertEquals("A", db.getNote(first.id)?.content)
        assertEquals("B", db.getNote(second.id)?.content)
    }

    @Test
    fun failedUpdateRemainsAvailableForRetry() = runTest {
        val db = InMemoryVoxNotesStore()
        val note = db.createNote("One")
        var fail = true
        val flaky = object : VoxNotesStore by db {
            override suspend fun updateNote(id: Long, patch: NotePatch): VoxNote? {
                if (fail) throw IOException("offline")
                return db.updateNote(id, patch)
            }
        }
        val saves =
            NoteAutosave(flaky, this, StorageDispatchers(StandardTestDispatcher(testScheduler)))
        val draft = saves.open(note)
        draft.edit(draft.text.copy(body = "unsaved"))
        advanceUntilIdle()
        assertTrue(draft.saveFailed.value)
        assertSame(draft, saves.open(note))
        assertEquals("", db.getNote(note.id)?.content)
        fail = false
        draft.edit(draft.text, immediate = true)
        advanceUntilIdle()
        assertFalse(draft.isPending)
        assertFalse(draft.saveFailed.value)
        assertEquals("unsaved", db.getNote(note.id)?.content)
    }
}
