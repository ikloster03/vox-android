package ru.vox.core.data.tasks

import kotlinx.coroutines.flow.StateFlow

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
 */
interface VoxTasksStore {
    val projects: StateFlow<List<TaskProject>>
    val tasks: StateFlow<List<VoxTask>>

    fun listProjects(): List<TaskProject>
    fun getProject(id: Long): TaskProject?
    fun findProjectByName(name: String): TaskProject?
    fun createProject(name: String): TaskProject
    fun renameProject(id: Long, newName: String): TaskProject?
    fun deleteProject(id: Long): Boolean
    /** Creates the project if missing; returns existing on case-insensitive match. */
    fun getOrCreateProject(name: String): TaskProject

    fun listTasks(filter: TaskListFilter = TaskListFilter()): List<VoxTask>
    fun getTask(id: Long): VoxTask?
    fun findTaskByTitle(title: String, preferActive: Boolean = true): VoxTask?
    fun createTask(
        title: String,
        description: String? = null,
        projectId: Long? = null,
        startTimeMs: Long? = null,
        endTimeMs: Long? = null,
        deadlineMs: Long? = null,
    ): VoxTask

    fun updateTask(id: Long, patch: TaskPatch): VoxTask?
    fun setCompleted(id: Long, completed: Boolean): VoxTask?
    fun deleteTask(id: Long): Boolean

    fun formatTaskShareText(task: VoxTask): String =
        TaskShareFormatter.formatTask(task)

    fun formatTasksShareText(tasks: List<VoxTask>, heading: String? = null): String =
        TaskShareFormatter.formatList(tasks, heading)
}
