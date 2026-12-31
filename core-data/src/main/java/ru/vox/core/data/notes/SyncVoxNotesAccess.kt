package ru.vox.core.data.notes

import kotlinx.coroutines.runBlocking

/**
 * Sync facade for call sites that are not yet suspend (builtin scenarios).
 * Disk work still runs on the store's I/O dispatcher via the suspend APIs.
 */
class SyncVoxNotesAccess(private val store: VoxNotesStore) {
    fun createNote(title: String, content: String? = null): VoxNote =
        runBlocking { store.createNote(title, content) }

    fun getNote(id: Long): VoxNote? = runBlocking { store.getNote(id) }

    fun updateNote(id: Long, patch: NotePatch): VoxNote? =
        runBlocking { store.updateNote(id, patch) }

    fun deleteNote(id: Long): Boolean = runBlocking { store.deleteNote(id) }
}
