package ru.vox.core.agent

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoxTasksToolsTest {

    @Test
    fun registry_containsAllSixTools() {
        val tools = VoxTasksTools.tools()
        assertEquals(VoxTasksTools.ALL_NAMES, tools.map { it.name }.toSet())
    }

    @Test
    fun delete_isSensitive_createListUpdateShare_areSafe() {
        val byName = VoxTasksTools.tools().associateBy { it.name }
        assertEquals(ToolSensitivity.SENSITIVE, byName[VoxTasksTools.DELETE]!!.sensitivity)
        assertEquals(ToolSensitivity.SAFE, byName[VoxTasksTools.CREATE]!!.sensitivity)
        assertEquals(ToolSensitivity.SAFE, byName[VoxTasksTools.LIST]!!.sensitivity)
        assertEquals(ToolSensitivity.SAFE, byName[VoxTasksTools.UPDATE]!!.sensitivity)
        assertEquals(ToolSensitivity.SAFE, byName[VoxTasksTools.SHARE]!!.sensitivity)
        assertEquals(ToolSensitivity.SAFE, byName[VoxTasksTools.PROJECTS]!!.sensitivity)
    }

    @Test
    fun confirmationGuard_blocksDeleteAndProjectsDelete() {
        val guard = ConfirmationGuard()
        val tools = VoxTasksTools.tools().associateBy { it.name }
        assertEquals(
            ConfirmationGuard.Decision.AWAIT_CONFIRMATION,
            guard.beforeExecute(
                tools[VoxTasksTools.DELETE]!!,
                """{"task_id_or_title":"x"}""",
                "delete",
            ),
        )
        guard.clear()
        assertEquals(
            ConfirmationGuard.Decision.AWAIT_CONFIRMATION,
            guard.beforeExecute(
                tools[VoxTasksTools.PROJECTS]!!,
                """{"action":"delete","name":"Home"}""",
                "delete project",
            ),
        )
        guard.clear()
        assertEquals(
            ConfirmationGuard.Decision.ALLOW,
            guard.beforeExecute(
                tools[VoxTasksTools.PROJECTS]!!,
                """{"action":"list"}""",
                "list",
            ),
        )
        assertEquals(
            ConfirmationGuard.Decision.ALLOW,
            guard.beforeExecute(
                tools[VoxTasksTools.CREATE]!!,
                """{"title":"Buy milk"}""",
                "create",
            ),
        )
    }

    @Test
    fun create_invokesBridge() = runBlocking {
        var seen: String? = null
        val tool = VoxTasksTools.tools(
            create = { title, _, _, _, _, _ ->
                seen = title
                ToolResult.Ok("ok:$title")
            },
        ).first { it.name == VoxTasksTools.CREATE }
        val result = tool.execute("""{"title":"Milk"}""", ToolContext())
        assertTrue(result is ToolResult.Ok)
        assertEquals("Milk", seen)
    }

    @Test
    fun isProjectsDelete_parsesAction() {
        assertTrue(VoxTasksTools.isProjectsDelete("""{"action":"delete","name":"A"}"""))
        assertTrue(VoxTasksTools.isProjectsDelete("""{"action":"DELETE"}"""))
        assertFalse(VoxTasksTools.isProjectsDelete("""{"action":"list"}"""))
        assertFalse(VoxTasksTools.isProjectsDelete("{}"))
    }

    @Test
    fun formatter_describesVoxTasks() {
        assertTrue(
            ToolCallFormatter.describeForUser(
                VoxTasksTools.CREATE,
                """{"title":"Milk"}""",
            ).contains("Milk"),
        )
        assertNotNull(
            ToolCallFormatter.describeForUser(
                VoxTasksTools.DELETE,
                """{"task_id_or_title":"1"}""",
            ),
        )
    }
}
