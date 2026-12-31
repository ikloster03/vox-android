package ru.vox.core.data.tasks

import kotlinx.coroutines.runBlocking
import ru.vox.core.data.storage.StorageDispatchers

/**
 * Sync facade for builtin scenario workers that are not yet suspend.
 *
 * Temporary for roadmap 11. Disk work still hops via the store's suspend APIs;
 * the caller thread waits. Must not be used from the main looper — see
 * [StorageDispatchers.warnIfMain].
 */
class SyncVoxTasksAccess(
    private val store: VoxTasksStore,
    private val storageDispatchers: StorageDispatchers = StorageDispatchers(),
) {
    fun createTask(title: String): VoxTask {
        storageDispatchers.warnIfMain("SyncVoxTasksAccess.createTask")
        return runBlocking { store.createTask(title) }
    }

    fun getTask(id: Long): VoxTask? {
        storageDispatchers.warnIfMain("SyncVoxTasksAccess.getTask")
        return runBlocking { store.getTask(id) }
    }

    fun updateTask(id: Long, patch: TaskPatch): VoxTask? {
        storageDispatchers.warnIfMain("SyncVoxTasksAccess.updateTask")
        return runBlocking { store.updateTask(id, patch) }
    }

    fun deleteTask(id: Long): Boolean {
        storageDispatchers.warnIfMain("SyncVoxTasksAccess.deleteTask")
        return runBlocking { store.deleteTask(id) }
    }
}
