package ru.vox.core.data.tasks

data class TaskProject(
    val id: Long,
    val name: String,
    val createdAtMs: Long,
    val sortOrder: Int,
)

data class VoxTask(
    val id: Long,
    val title: String,
    val description: String? = null,
    val projectId: Long? = null,
    val projectName: String? = null,
    val isCompleted: Boolean = false,
    val startTimeMs: Long? = null,
    val endTimeMs: Long? = null,
    val deadlineMs: Long? = null,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val completedAtMs: Long? = null,
)

enum class TaskDueFilter {
    ANY,
    HAS_DEADLINE,
    OVERDUE,
    DUE_TODAY,
    /** Deadline strictly after the end of the local calendar day that contains [TaskListFilter.nowMs]. */
    UPCOMING,
    DUE_THIS_WEEK,
    NO_DEADLINE,
}

data class TaskListFilter(
    val projectId: Long? = null,
    /** When true, only that project; when null projectId and [unassignedOnly], tasks with no project. */
    val unassignedOnly: Boolean = false,
    val includeCompleted: Boolean = false,
    val completedOnly: Boolean = false,
    val query: String? = null,
    val dueFilter: TaskDueFilter = TaskDueFilter.ANY,
    val nowMs: Long = System.currentTimeMillis(),
)
