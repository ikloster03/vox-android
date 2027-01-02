package ru.vox.core.data.notes

import kotlinx.coroutines.flow.StateFlow
import ru.vox.core.data.storage.StorageLoadState

/**
 * Offline notes repository. Implementations must be thread-safe.
 * Disk / SQLite work runs via suspend APIs on an injected I/O dispatcher.
 */
interface VoxNotesStore {
    val loadState: StateFlow<StorageLoadState>
    val notebooks: StateFlow<List<NoteNotebook>>
    val notes: StateFlow<List<VoxNote>>

    /** Load or reload from durable storage. Never clears prior data on failure. */
    suspend fun load()

    suspend fun listNotebooks(): List<NoteNotebook>
    suspend fun getNotebook(id: Long): NoteNotebook?
    suspend fun findNotebookByName(name: String): NoteNotebook?
    suspend fun createNotebook(name: String): NoteNotebook
    suspend fun renameNotebook(id: Long, newName: String): NoteNotebook?
    suspend fun deleteNotebook(id: Long): Boolean

    /** Creates the notebook if missing; returns existing on case-insensitive match. */
    suspend fun getOrCreateNotebook(name: String): NoteNotebook

    suspend fun listNotes(filter: NoteListFilter = NoteListFilter()): List<VoxNote>
    suspend fun getNote(id: Long): VoxNote?
    suspend fun findNoteByTitle(title: String): VoxNote?
    suspend fun createNote(
        title: String,
        content: String? = null,
        notebookId: Long? = null,
        preserveOriginalText: Boolean = false,
    ): VoxNote

    suspend fun updateNote(id: Long, patch: NotePatch): VoxNote?
    suspend fun deleteNote(id: Long): Boolean

    suspend fun searchNotes(query: String, notebookId: Long? = null): List<NoteSearchMatch>
    suspend fun searchInNote(noteId: Long, query: String): List<NoteSearchMatch>
}
