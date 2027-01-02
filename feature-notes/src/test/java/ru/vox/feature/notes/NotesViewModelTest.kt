package ru.vox.feature.notes

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.core.data.notes.InMemoryVoxNotesStore
import ru.vox.core.data.notes.NoteAutosave
import ru.vox.core.data.notes.VoxNote
import ru.vox.core.data.notes.VoxNotesStore
import ru.vox.core.data.storage.StorageDispatchers

@OptIn(ExperimentalCoroutinesApi::class)
class NotesViewModelTest {
    private suspend fun TestScope.withModel(
        store: VoxNotesStore,
        block: suspend (NotesViewModel) -> Unit,
    ) {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val saves = NoteAutosave(store, this, StorageDispatchers(dispatcher))
        val model = NotesViewModel(store, saves, SavedStateHandle(), { null }, {})
        try {
            runCurrent()
            block(model)
        } finally {
            model.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun switchDuringDebounceRejectsLateEditorCallbacks() = runTest {
        val db = InMemoryVoxNotesStore()
        val a = db.createNote("A", "first")
        val b = db.createNote("B", "second")
        withModel(db) { model ->
            model.dispatch(NotesAction.Select(a.id))
            val old = model.state.value
            model.dispatch(NotesAction.Edit(old.editorKey, old.text.copy(body = "new")))
            advanceTimeBy(449)
            assertEquals("first", db.getNote(a.id)?.content)
            model.dispatch(NotesAction.Select(b.id))
            model.dispatch(NotesAction.Edit(old.editorKey, old.text.copy(body = "late")))
            advanceUntilIdle()
            assertEquals("new", db.getNote(a.id)?.content)
            assertEquals("second", db.getNote(b.id)?.content)
            assertEquals("second", model.state.value.text.body)
        }
    }

    @Test
    fun reattachedCollectorCanEditAndRetryFailedInsertOnce() = runTest {
        val db = InMemoryVoxNotesStore()
        val store = object : VoxNotesStore by db {
            var offline = true
            override suspend fun createNote(
                title: String,
                content: String?,
                notebookId: Long?,
                preserveOriginalText: Boolean,
            ): VoxNote {
                if (offline) throw IOException()
                return db.createNote(title, content, notebookId, preserveOriginalText)
            }
        }
        withModel(store) { model ->
            val editor = model.state.first()
            val draft = NoteAutosave.Text("Title", "first", true)
            model.dispatch(NotesAction.Edit(editor.editorKey, draft))
            advanceUntilIdle()
            val reattached = model.state.first()
            assertTrue(reattached.failed)
            assertEquals(draft, reattached.text)
            model.dispatch(NotesAction.Edit(reattached.editorKey, draft.copy(body = "edited")))
            advanceUntilIdle()
            store.offline = false
            model.dispatch(NotesAction.Retry)
            model.dispatch(NotesAction.Retry)
            advanceUntilIdle()
            assertFalse(model.state.value.failed)
            assertEquals("edited", db.notes.value.single().content)
            assertEquals(db.notes.value.single().id, model.state.value.selected)
        }
    }

    @Test
    fun filterAndDeletionRequireMatchingConfirmation() = runTest {
        val db = InMemoryVoxNotesStore()
        val book = db.createNotebook("Work")
        val a = db.createNote("A", notebookId = book.id)
        val b = db.createNote("B")
        withModel(db) { model ->
            model.dispatch(NotesAction.Filter(NotesNotebookFilter.Notebook(book.id)))
            assertEquals(listOf(a), model.state.value.drawerNotes)
            model.dispatch(NotesAction.RequestDelete(a))
            model.dispatch(NotesAction.ConfirmDelete(b.id))
            advanceUntilIdle()
            assertEquals(2, db.notes.value.size)
            model.dispatch(NotesAction.ConfirmDelete(a.id))
            advanceUntilIdle()
            assertEquals(listOf(b), db.notes.value)
            assertTrue(model.state.value.drawerNotes.isEmpty())
        }
    }
}
