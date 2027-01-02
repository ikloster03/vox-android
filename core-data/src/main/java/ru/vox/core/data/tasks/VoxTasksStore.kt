package ru.vox.core.data.tasks

import kotlinx.coroutines.flow.StateFlow
import ru.vox.core.data.storage.StorageLoadState

/** Optional field patch: omit = unchanged, set null = clear (where nullable). */
data class OptionalLong(val value: Long?)
data class OptionalString(val value: String?)
data class OptionalProjectRef(val projectId: Long?)

data class TaskPatch(
    val title: String? = null,
    val description: OptionalString? = null,
    val project: OptionalProjectRef? = null,
    val startTimeMs: OptionalLong? = null,
    val endTimeMs: OptionalLong? = null,
    val deadlineMs: OptionalLong? = null,
    val isCompleted: Boolean? = null,
)

/**
 * Offline tasks repository. Implementations must be thread-safe.
 * Disk / SQLite work runs via suspend APIs on an injected I/O dispatcher.
 */
interface VoxTasksStore {
    val loadState: StateFlow<StorageLoadState>
    val projects: StateFlow<List<TaskProject>>
    val tasks: StateFlow<List<VoxTask>>

    /** Load or reload from durable storage. Never clears prior data on failure. */
    suspend fun load()

    suspend fun listProjects(): List<TaskProject>
    suspend fun getProject(id: Long): TaskProject?
    suspend fun findProjectByName(name: String): TaskProject?
    suspend fun createProject(name: String): TaskProject
    suspend fun renameProject(id: Long, newName: String): TaskProject?
    suspend fun deleteProject(id: Long): Boolean

    /** Creates the project if missing; returns existing on case-insensitive match. */
    suspend fun getOrCreateProject(name: String): TaskProject

    suspend fun listTasks(filter: TaskListFilter = TaskListFilter()): List<VoxTask>
    suspend fun getTask(id: Long): VoxTask?
    suspend fun findTaskByTitle(title: String, preferActive: Boolean = true): VoxTask?
    suspend fun createTask(
        title: String,
        description: String? = null,
        projectId: Long? = null,
        startTimeMs: Long? = null,
        endTimeMs: Long? = null,
        deadlineMs: Long? = null,
    ): VoxTask

    suspend fun updateTask(id: Long, patch: TaskPatch): VoxTask?
    suspend fun setCompleted(id: Long, completed: Boolean): VoxTask?
    suspend fun deleteTask(id: Long): Boolean

    fun formatTaskShareText(task: VoxTask): String = TaskShareFormatter.formatTask(task)

    fun formatTasksShareText(tasks: List<VoxTask>, heading: String? = null): String =
        TaskShareFormatter.formatList(tasks, heading)
}
