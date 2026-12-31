package ru.vox.core.data.tasks

import kotlinx.coroutines.runBlocking

/**
 * Sync facade for call sites that are not yet suspend (builtin scenarios).
 * Disk work still runs on the store's I/O dispatcher via the suspend APIs.
 */
class SyncVoxTasksAccess(private val store: VoxTasksStore) {
    fun createTask(title: String): VoxTask = runBlocking { store.createTask(title) }

    fun getTask(id: Long): VoxTask? = runBlocking { store.getTask(id) }

    fun updateTask(id: Long, patch: TaskPatch): VoxTask? =
        runBlocking { store.updateTask(id, patch) }

    fun deleteTask(id: Long): Boolean = runBlocking { store.deleteTask(id) }
}
