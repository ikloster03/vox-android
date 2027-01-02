package ru.vox.core.data.tasks

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoxTasksStoreTest {
    private val now = 1_700_000_000_000L
    private val store = InMemoryVoxTasksStore(clock = { now })

    @Test
    fun createProject_andTask_withFields() {
        runBlocking {
            val project = store.createProject("Работа")
            val task = store.createTask(
                title = "Отчёт",
                description = "Квартальный",
                projectId = project.id,
                startTimeMs = now + 1_000,
                endTimeMs = now + 2_000,
                deadlineMs = now + 86_400_000,
            )
            assertEquals("Отчёт", task.title)
            assertEquals("Квартальный", task.description)
            assertEquals(project.id, task.projectId)
            assertEquals("Работа", task.projectName)
            assertFalse(task.isCompleted)
            assertEquals(now + 1_000, task.startTimeMs)
            assertEquals(now + 2_000, task.endTimeMs)
            assertEquals(now + 86_400_000, task.deadlineMs)
        }
    }

    @Test
    fun deleteProject_setsTaskProjectNull() {
        runBlocking {
            val project = store.createProject("Дом")
            val task = store.createTask("Купить молоко", projectId = project.id)
            assertTrue(store.deleteProject(project.id))
            val refreshed = store.getTask(task.id)!!
            assertNull(refreshed.projectId)
            assertNull(refreshed.projectName)
        }
    }

    @Test
    fun filter_byProjectQueryAndStatus() {
        runBlocking {
            val home = store.createProject("Дом")
            val work = store.createProject("Работа")
            store.createTask("Купить молоко", projectId = home.id)
            store.createTask("Молоко для офиса", projectId = work.id)
            val done = store.createTask("Старое молоко", projectId = home.id)
            store.setCompleted(done.id, true)

            val filtered = store.listTasks(
                TaskListFilter(
                    projectId = home.id,
                    query = "молоко",
                    includeCompleted = false,
                ),
            )
            assertEquals(1, filtered.size)
            assertEquals("Купить молоко", filtered[0].title)
        }
    }

    @Test
    fun completion_setsAndClearsCompletedAt() {
        runBlocking {
            val task = store.createTask("Сделать")
            val done = store.setCompleted(task.id, true)!!
            assertTrue(done.isCompleted)
            assertEquals(now, done.completedAtMs)
            val undone = store.setCompleted(task.id, false)!!
            assertFalse(undone.isCompleted)
            assertNull(undone.completedAtMs)
        }
    }

    @Test
    fun updateTask_patchFields() {
        runBlocking {
            val project = store.createProject("A")
            val task = store.createTask("T1", description = "d")
            val updated = store.updateTask(
                task.id,
                TaskPatch(
                    title = "T2",
                    description = OptionalString("new"),
                    project = OptionalProjectRef(project.id),
                    deadlineMs = OptionalLong(now + 5),
                ),
            )!!
            assertEquals("T2", updated.title)
            assertEquals("new", updated.description)
            assertEquals(project.id, updated.projectId)
            assertEquals(now + 5, updated.deadlineMs)
        }
    }

    @Test
    fun shareText_includesKeyFields() {
        runBlocking {
            val project = store.createProject("Inbox")
            val task = store.createTask(
                title = "Call",
                description = "Mom",
                projectId = project.id,
                startTimeMs = now,
                endTimeMs = now + 60_000,
                deadlineMs = now + 120_000,
            )
            val text = store.formatTaskShareText(task)
            assertTrue(text.contains("Call"))
            assertTrue(text.contains("Mom"))
            assertTrue(text.contains("Inbox"))
            assertTrue(text.contains("Start:"))
            assertTrue(text.contains("End:"))
            assertTrue(text.contains("Deadline:"))
        }
    }

    @Test
    fun getOrCreateProject_isCaseInsensitive() {
        runBlocking {
            val a = store.createProject("Работа")
            val b = store.getOrCreateProject("работа")
            assertEquals(a.id, b.id)
            assertEquals(1, store.listProjects().size)
        }
    }

    @Test
    fun findTaskByTitle_prefersActive() {
        runBlocking {
            val first = store.createTask("Повтор")
            store.setCompleted(first.id, true)
            val second = store.createTask("Повтор")
            val found = store.findTaskByTitle("Повтор", preferActive = true)
            assertNotNull(found)
            assertEquals(second.id, found!!.id)
        }
    }

    @Test
    fun dueFilter_overdue() {
        runBlocking {
            store.createTask("late", deadlineMs = now - 1)
            store.createTask("future", deadlineMs = now + 10_000)
            val overdue = store.listTasks(
                TaskListFilter(dueFilter = TaskDueFilter.OVERDUE, nowMs = now),
            )
            assertEquals(1, overdue.size)
            assertEquals("late", overdue[0].title)
        }
    }
}
