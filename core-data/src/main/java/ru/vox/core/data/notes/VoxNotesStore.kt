package ru.vox.core.data.notes

import kotlinx.coroutines.flow.StateFlow

/**
 * Offline notes repository. Implementations must be thread-safe.
 */
interface VoxNotesStore {
    val notebooks: StateFlow<List<NoteNotebook>>
    val notes: StateFlow<List<VoxNote>>

    fun listNotebooks(): List<NoteNotebook>
    fun getNotebook(id: Long): NoteNotebook?
    fun findNotebookByName(name: String): NoteNotebook?
    fun createNotebook(name: String): NoteNotebook
    fun renameNotebook(id: Long, newName: String): NoteNotebook?
    fun deleteNotebook(id: Long): Boolean
    /** Creates the notebook if missing; returns existing on case-insensitive match. */
    fun getOrCreateNotebook(name: String): NoteNotebook

    fun listNotes(filter: NoteListFilter = NoteListFilter()): List<VoxNote>
    fun getNote(id: Long): VoxNote?
    fun findNoteByTitle(title: String): VoxNote?
    fun createNote(
        title: String,
        content: String? = null,
        notebookId: Long? = null,
        preserveOriginalText: Boolean = false,
    ): VoxNote

    fun updateNote(id: Long, patch: NotePatch): VoxNote?
    fun deleteNote(id: Long): Boolean

    fun searchNotes(query: String, notebookId: Long? = null): List<NoteSearchMatch>
    fun searchInNote(noteId: Long, query: String): List<NoteSearchMatch>
}
