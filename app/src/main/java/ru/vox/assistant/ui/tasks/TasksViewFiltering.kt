package ru.vox.assistant.ui.tasks

import ru.vox.core.data.tasks.TaskDueFilter
import ru.vox.core.data.tasks.TaskDueTime
import ru.vox.core.data.tasks.TaskListFilter
import ru.vox.core.data.tasks.TaskProject
import ru.vox.core.data.tasks.VoxTask

/** Todoist-style view selection for the Tasks tab. */
sealed class TasksViewFilter {
    data object Inbox : TasksViewFilter()
    data object Today : TasksViewFilter()
    data object Upcoming : TasksViewFilter()
    data object All : TasksViewFilter()
    data class Project(val project: TaskProject) : TasksViewFilter()
}

object TasksViewFiltering {
    fun filterTasks(tasks: List<VoxTask>, filter: TaskListFilter): List<VoxTask> = tasks
        .asSequence()
        .filter { matches(it, filter) }
        .sortedWith(
            compareBy<VoxTask> { it.isCompleted }
                .thenBy { it.deadlineMs ?: Long.MAX_VALUE }
                .thenByDescending { it.updatedAtMs },
        )
        .toList()

    private fun matches(task: VoxTask, filter: TaskListFilter): Boolean {
        if (filter.completedOnly && !task.isCompleted) return false
        if (!filter.includeCompleted && !filter.completedOnly && task.isCompleted) return false
        if (filter.unassignedOnly && task.projectId != null) return false
        if (filter.projectId != null && task.projectId != filter.projectId) return false
        val q = filter.query?.trim().orEmpty()
        if (q.isNotEmpty()) {
            val hay = listOfNotNull(task.title, task.description, task.projectName)
                .joinToString(" ")
            if (!hay.contains(q, ignoreCase = true)) return false
        }
        return TaskDueTime.matchesDue(task, filter.dueFilter, filter.nowMs)
    }

    fun toListFilter(
        view: TasksViewFilter,
        includeCompleted: Boolean,
        nowMs: Long = System.currentTimeMillis(),
    ): TaskListFilter = when (view) {
        TasksViewFilter.Inbox -> TaskListFilter(
            unassignedOnly = true,
            includeCompleted = includeCompleted,
            nowMs = nowMs,
        )
        TasksViewFilter.Today -> TaskListFilter(
            dueFilter = TaskDueFilter.DUE_TODAY,
            includeCompleted = includeCompleted,
            nowMs = nowMs,
        )
        TasksViewFilter.Upcoming -> TaskListFilter(
            dueFilter = TaskDueFilter.UPCOMING,
            includeCompleted = includeCompleted,
            nowMs = nowMs,
        )
        TasksViewFilter.All -> TaskListFilter(
            includeCompleted = includeCompleted,
            nowMs = nowMs,
        )
        is TasksViewFilter.Project -> TaskListFilter(
            projectId = view.project.id,
            includeCompleted = includeCompleted,
            nowMs = nowMs,
        )
    }

    fun titleRes(view: TasksViewFilter): Int = when (view) {
        TasksViewFilter.Inbox -> ru.vox.assistant.R.string.tasks_view_inbox
        TasksViewFilter.Today -> ru.vox.assistant.R.string.tasks_view_today
        TasksViewFilter.Upcoming -> ru.vox.assistant.R.string.tasks_view_upcoming
        TasksViewFilter.All -> ru.vox.assistant.R.string.tasks_filter_all
        is TasksViewFilter.Project -> 0
    }

    fun title(view: TasksViewFilter, strings: (Int) -> String): String = when (view) {
        is TasksViewFilter.Project -> view.project.name
        else -> strings(titleRes(view))
    }
}
