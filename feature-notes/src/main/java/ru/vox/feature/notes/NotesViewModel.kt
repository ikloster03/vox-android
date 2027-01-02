package ru.vox.feature.notes

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import ru.vox.core.data.notes.NoteAutosave
import ru.vox.core.data.notes.NoteNotebook
import ru.vox.core.data.notes.VoxNote
import ru.vox.core.data.notes.VoxNotesStore
import ru.vox.core.data.storage.StorageLoadState

data class NotesUiState(
    val notes: List<VoxNote> = emptyList(),
    val notebooks: List<NoteNotebook> = emptyList(),
    val load: StorageLoadState = StorageLoadState.Loading,
    val filter: NotesNotebookFilter = NotesNotebookFilter.All,
    val sort: NotesDrawerSort = NotesDrawerSort.UpdatedNewest,
    val query: String = "",
    val editorKey: Long = 0,
    val selected: Long? = null,
    val text: NoteAutosave.Text = NoteAutosave.Text("", "", false),
    val failed: Boolean = false,
    val pendingDelete: VoxNote? = null,
) {
    val drawerNotes get() = NotesPureWriterSelection.drawerNotes(notes, filter, query, sort)
}

sealed interface NotesAction {
    data class Select(val id: Long) : NotesAction
    data class Filter(val filter: NotesNotebookFilter) : NotesAction
    data class Search(val query: String) : NotesAction
    data object ToggleSort : NotesAction
    data class Edit(val key: Long, val text: NoteAutosave.Text) : NotesAction
    data class New(val title: String) : NotesAction
    data object Retry : NotesAction
    data object Reload : NotesAction
    data class RequestDelete(val note: VoxNote?) : NotesAction
    data class ConfirmDelete(val id: Long) : NotesAction
    data class SaveNotebook(val id: Long?, val name: String) : NotesAction
    data class DeleteNotebook(val id: Long) : NotesAction
}

enum class Notice { Created, Deleted, NotebookCreated, NotebookRenamed, NotebookDeleted }

class NotesViewModel(
    private val store: VoxNotesStore,
    private val autosave: NoteAutosave,
    private val saved: SavedStateHandle,
    private val lastOpened: suspend () -> Long?,
    private val rememberId: (Long?) -> Unit,
) : ViewModel() {
    private val mutable = MutableStateFlow(NotesUiState())
    val state = mutable.asStateFlow()
    private var ui: NotesUiState
        get() = mutable.value
        set(value) {
            mutable.value = value
        }
    private val messages = Channel<Pair<Notice, String>>(Channel.BUFFERED)
    val notices = messages.receiveAsFlow()
    private var draft: NoteAutosave.Draft? = null
    private var observer: Job? = null

    init {
        viewModelScope.launch {
            val filter = saved.get<Long>("filter")?.let { NotesNotebookFilter.Notebook(it) }
            val initial = saved.get<Long>("selected") ?: lastOpened()
            ui = ui.copy(filter = filter ?: NotesNotebookFilter.All, selected = initial)
            combine(store.notes, store.notebooks, store.loadState) { notes, books, load ->
                Triple(notes, books, load)
            }.collect { (notes, books, load) ->
                ui = ui.copy(notes = notes, notebooks = books, load = load)
                if (load == StorageLoadState.Ready || notes.isNotEmpty()) reconcile()
            }
        }
    }

    private val bookId get() = (ui.filter as? NotesNotebookFilter.Notebook)?.id

    private fun reconcile() {
        if (bookId != null && ui.notebooks.none { it.id == bookId }) {
            changeFilter(NotesNotebookFilter.All)
            return
        }
        val current = draft
        if (current?.awaitingInsert() == true) return
        val filtered = NotesPureWriterSelection.filterNotes(ui.notes, ui.filter)
        val selected = current?.id?.value ?: ui.selected
        val id = NotesPureWriterSelection.resolveActiveNoteId(filtered, selected)
        val note = filtered.firstOrNull { it.id == id }
        val changedBook = id == null && current?.notebookId != bookId
        if (current == null || selected != id || changedBook) {
            open(autosave.open(note, bookId))
        } else if (note != null && !current.isPending) {
            val stored = NoteAutosave.Text(note.title, note.content, note.preserveOriginalText)
            if (stored != current.text) open(autosave.open(note, bookId))
        }
    }

    private fun NoteAutosave.Draft.awaitingInsert() =
        isPending && id.value == null && notebookId == bookId

    private fun changeFilter(filter: NotesNotebookFilter) {
        ui = ui.copy(filter = filter)
        saved["filter"] = bookId
        reconcile()
    }

    private fun open(next: NoteAutosave.Draft, announce: Boolean = false) {
        observer?.cancel()
        draft = next
        ui = ui.copy(
            editorKey = ui.editorKey + 1,
            selected = next.id.value,
            text = next.text,
            failed = next.saveFailed.value,
        )
        observer = viewModelScope.launch {
            var created = announce
            combine(next.id, next.saveFailed) { id, failed ->
                id to failed
            }.collect { (id, failed) ->
                if (draft !== next) return@collect
                ui = ui.copy(selected = id, failed = failed)
                if (saved.get<Long>("selected") != id || !saved.contains("selected")) {
                    saved["selected"] = id
                    rememberId(id)
                }
                if (created && id != null) {
                    created = false
                    messages.send(Notice.Created to next.text.title)
                }
            }
        }
    }

    fun dispatch(action: NotesAction) {
        when (action) {
            is NotesAction.Select -> ui.drawerNotes.firstOrNull { it.id == action.id }?.let {
                open(autosave.open(it, bookId))
            }
            is NotesAction.Filter -> changeFilter(action.filter)
            is NotesAction.Search -> ui = ui.copy(query = action.query)
            NotesAction.ToggleSort -> ui = ui.copy(
                sort = when (ui.sort) {
                    NotesDrawerSort.UpdatedNewest -> NotesDrawerSort.TitleAsc
                    NotesDrawerSort.TitleAsc -> NotesDrawerSort.UpdatedNewest
                },
            )
            is NotesAction.Edit -> if (action.key == ui.editorKey && action.text != ui.text) {
                draft?.edit(action.text)
                ui = ui.copy(text = action.text, failed = false)
            }
            is NotesAction.New -> {
                val next = autosave.open(null, bookId)
                if (!next.isPending) {
                    next.edit(NoteAutosave.Text(action.title, "", false), immediate = true)
                }
                open(next, announce = true)
            }
            NotesAction.Retry -> draft?.let { it.edit(it.text, immediate = true) }
            NotesAction.Reload -> viewModelScope.launch { store.load() }
            is NotesAction.RequestDelete -> ui = ui.copy(pendingDelete = action.note)
            is NotesAction.ConfirmDelete -> confirmDelete(action.id)
            is NotesAction.SaveNotebook -> saveNotebook(action)
            is NotesAction.DeleteNotebook -> deleteNotebook(action.id)
        }
    }

    private fun confirmDelete(id: Long) {
        val note = ui.pendingDelete?.takeIf { it.id == id } ?: return
        ui = ui.copy(pendingDelete = null)
        viewModelScope.launch {
            if (store.deleteNote(id)) {
                autosave.forgetDeleted(id)
                messages.send(Notice.Deleted to note.title)
            }
        }
    }

    private fun saveNotebook(action: NotesAction.SaveNotebook) {
        viewModelScope.launch {
            if (action.id == null) {
                messages.send(Notice.NotebookCreated to store.createNotebook(action.name).name)
            } else {
                val book = store.renameNotebook(action.id, action.name) ?: return@launch
                messages.send(Notice.NotebookRenamed to book.name)
            }
        }
    }

    private fun deleteNotebook(id: Long) {
        val book = ui.notebooks.firstOrNull { it.id == id } ?: return
        viewModelScope.launch {
            if (store.deleteNotebook(id)) messages.send(Notice.NotebookDeleted to book.name)
        }
    }
}
