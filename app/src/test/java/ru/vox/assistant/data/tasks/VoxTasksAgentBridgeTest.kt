package ru.vox.assistant.data.tasks

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.core.agent.ToolResult
import ru.vox.core.data.tasks.InMemoryVoxTasksStore
import ru.vox.core.data.tasks.TaskListFilter

class VoxTasksAgentBridgeTest {
    private val store = InMemoryVoxTasksStore(clock = { 1_700_000_000_000L })
    private val bridge = VoxTasksAgentBridge(store)

    @Test
    fun createListUpdateDelete_roundTrip() = runBlocking {
        val created = bridge.create(
            title = "Купить молоко",
            description = "2л",
            project = "Дом",
            startTime = null,
            endTime = null,
            deadline = "завтра",
        )
        assertTrue(created is ToolResult.Ok)
        assertEquals(1, store.listProjects().size)

        val listed = bridge.list(
            project = "Дом",
            includeCompleted = false,
            query = "молоко",
            dueFilter = null,
        )
        assertTrue((listed as ToolResult.Ok).output.contains("Купить молоко"))

        val updated = bridge.update(
            taskIdOrTitle = "Купить молоко",
            title = null,
            description = null,
            project = null,
            startTime = null,
            endTime = null,
            deadline = null,
            isCompleted = true,
        )
        assertTrue(updated is ToolResult.Ok)
        assertTrue(
            store.listTasks(
                TaskListFilter(includeCompleted = true),
            ).single().isCompleted,
        )

        val deleted = bridge.delete("Купить молоко")
        assertTrue(deleted is ToolResult.Ok)
        assertTrue(
            store.listTasks(
                TaskListFilter(includeCompleted = true),
            ).isEmpty(),
        )
    }

    @Test
    fun projects_createRenameDelete() = runBlocking {
        assertTrue(bridge.projects("create", "Work", null) is ToolResult.Ok)
        assertTrue(bridge.projects("rename", "Work", "Office") is ToolResult.Ok)
        assertEquals("Office", store.listProjects().single().name)
        assertTrue(bridge.projects("delete", "Office", null) is ToolResult.Ok)
        assertTrue(store.listProjects().isEmpty())
    }

    @Test
    fun shareText_formatsTask() = runBlocking {
        bridge.create("Call", "Mom", "Inbox", null, null, null)
        val shared = bridge.shareText("Call")
        assertTrue(shared != null)
        assertTrue(shared!!.first.contains("Call"))
        assertTrue(shared.first.contains("Mom"))
    }
}
