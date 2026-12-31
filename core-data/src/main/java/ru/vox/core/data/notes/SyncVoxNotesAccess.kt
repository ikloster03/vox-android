package ru.vox.core.data.notes

import kotlinx.coroutines.runBlocking
import ru.vox.core.data.storage.StorageDispatchers

/**
 * Sync facade for builtin scenario workers that are not yet suspend.
 *
 * Temporary for roadmap 11. Disk work still hops via the store's suspend APIs;
 * the caller thread waits. Must not be used from the main looper — see
 * [StorageDispatchers.warnIfMain].
 */
class SyncVoxNotesAccess(
    private val store: VoxNotesStore,
    private val storageDispatchers: StorageDispatchers = StorageDispatchers(),
) {
    fun createNote(title: String, content: String? = null): VoxNote {
        storageDispatchers.warnIfMain("SyncVoxNotesAccess.createNote")
        return runBlocking { store.createNote(title, content) }
    }

    fun getNote(id: Long): VoxNote? {
        storageDispatchers.warnIfMain("SyncVoxNotesAccess.getNote")
        return runBlocking { store.getNote(id) }
    }

    fun updateNote(id: Long, patch: NotePatch): VoxNote? {
        storageDispatchers.warnIfMain("SyncVoxNotesAccess.updateNote")
        return runBlocking { store.updateNote(id, patch) }
    }

    fun deleteNote(id: Long): Boolean {
        storageDispatchers.warnIfMain("SyncVoxNotesAccess.deleteNote")
        return runBlocking { store.deleteNote(id) }
    }
}
