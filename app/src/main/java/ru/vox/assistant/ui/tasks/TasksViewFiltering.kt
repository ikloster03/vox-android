package ru.vox.assistant.ui.tasks

import ru.vox.core.data.tasks.TaskDueFilter
import ru.vox.core.data.tasks.TaskListFilter
import ru.vox.core.data.tasks.TaskProject

/** Todoist-style view selection for the Tasks tab. */
sealed class TasksViewFilter {
    data object Inbox : TasksViewFilter()
    data object Today : TasksViewFilter()
    data object Upcoming : TasksViewFilter()
    data object All : TasksViewFilter()
    data class Project(val project: TaskProject) : TasksViewFilter()
}

object TasksViewFiltering {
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
