package ru.vox.assistant.ui.tasks

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.core.data.tasks.InMemoryVoxTasksStore
import ru.vox.core.data.tasks.TaskDueFilter
import ru.vox.core.data.tasks.TaskDueTime
import ru.vox.core.data.tasks.TaskProject

class TasksViewFilteringTest {
    private val zone = java.time.ZoneId.systemDefault()
    private val now = java.time.ZonedDateTime.of(
        2026,
        12,
        24,
        12,
        0,
        0,
        0,
        zone,
    ).toInstant().toEpochMilli()

    @Test
    fun toListFilter_mapsViews() {
        runBlocking {
            val project = TaskProject(id = 3, name = "Дом", createdAtMs = now, sortOrder = 0)
            assertTrue(
                TasksViewFiltering.toListFilter(TasksViewFilter.Inbox, false, now).unassignedOnly,
            )
            assertEquals(
                TaskDueFilter.DUE_TODAY,
                TasksViewFiltering.toListFilter(TasksViewFilter.Today, false, now).dueFilter,
            )
            assertEquals(
                TaskDueFilter.UPCOMING,
                TasksViewFiltering.toListFilter(TasksViewFilter.Upcoming, true, now).dueFilter,
            )
            assertTrue(
                TasksViewFiltering.toListFilter(
                    TasksViewFilter.Upcoming,
                    true,
                    now,
                ).includeCompleted,
            )
            assertEquals(
                3L,
                TasksViewFiltering.toListFilter(
                    TasksViewFilter.Project(project),
                    false,
                    now,
                ).projectId,
            )
        }
    }

    @Test
    fun storeFilters_inboxTodayUpcomingProject() {
        runBlocking {
            val store = InMemoryVoxTasksStore(clock = { now })
            val home = store.createProject("Дом")
            store.createTask("Inbox item")
            store.createTask(
                "Today item",
                projectId = home.id,
                deadlineMs = TaskDueTime.startOfLocalDayMs(now, zone) + 8 * 3_600_000,
            )
            store.createTask(
                "Upcoming item",
                projectId = home.id,
                deadlineMs = TaskDueTime.startOfNextLocalDayMs(now, zone) + 3_600_000,
            )

            val inbox = store.listTasks(
                TasksViewFiltering.toListFilter(TasksViewFilter.Inbox, false, now),
            )
            assertEquals(listOf("Inbox item"), inbox.map { it.title })

            val today = store.listTasks(
                TasksViewFiltering.toListFilter(TasksViewFilter.Today, false, now),
            )
            assertEquals(listOf("Today item"), today.map { it.title })

            val upcoming = store.listTasks(
                TasksViewFiltering.toListFilter(TasksViewFilter.Upcoming, false, now),
            )
            assertEquals(listOf("Upcoming item"), upcoming.map { it.title })

            val project = store.listTasks(
                TasksViewFiltering.toListFilter(TasksViewFilter.Project(home), false, now),
            )
            assertEquals(setOf("Today item", "Upcoming item"), project.map { it.title }.toSet())
        }
    }

    @Test
    fun title_usesProjectName() {
        runBlocking {
            val project = TaskProject(id = 1, name = "Работа", createdAtMs = now, sortOrder = 0)
            assertEquals(
                "Работа",
                TasksViewFiltering.title(TasksViewFilter.Project(project)) { "x" },
            )
            assertEquals(
                "Inbox",
                TasksViewFiltering.title(TasksViewFilter.Inbox) {
                    if (it == ru.vox.assistant.R.string.tasks_view_inbox) "Inbox" else "?"
                },
            )
        }
    }
}
