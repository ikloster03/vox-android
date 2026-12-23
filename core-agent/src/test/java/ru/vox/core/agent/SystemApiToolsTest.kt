package ru.vox.core.agent

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemApiToolsTest {

    @Test
    fun registry_includesAllSystemApiTools() = runBlocking {
        val tools = SystemApiTools.tools()
        val names = tools.map { it.name }.toSet()
        assertTrue(names.contains(SystemApiTools.SEARCH_CONTACTS))
        assertTrue(names.contains(SystemApiTools.CREATE_CONTACT))
        assertTrue(names.contains(SystemApiTools.CALL_PHONE))
        assertTrue(names.contains(SystemApiTools.GET_CALL_LOG))
        assertTrue(names.contains(SystemApiTools.READ_SMS))
        assertTrue(names.contains(SystemApiTools.SEND_SMS))
        assertTrue(names.contains(SystemApiTools.LIST_CALENDAR_EVENTS))
        assertTrue(names.contains(SystemApiTools.CREATE_CALENDAR_EVENT))
        assertTrue(names.contains(SystemApiTools.DELETE_CALENDAR_EVENT))
        assertTrue(names.contains(SystemApiTools.MEDIA_CONTROL))
        assertTrue(names.contains(SystemApiTools.SET_VOLUME))
    }

    @Test
    fun deleteCalendarEvent_isSensitive() {
        val tool = SystemApiTools.tools().first { it.name == SystemApiTools.DELETE_CALENDAR_EVENT }
        assertEquals(ToolSensitivity.SENSITIVE, tool.sensitivity)
    }

    @Test
    fun sendSms_isSafe() {
        val tool = SystemApiTools.tools().first { it.name == SystemApiTools.SEND_SMS }
        assertEquals(ToolSensitivity.SAFE, tool.sensitivity)
    }

    @Test
    fun searchContacts_invokesInjector() = runBlocking {
        var seen = ""
        val tools = SystemApiTools.tools(
            searchContacts = { q ->
                seen = q
                ToolResult.Ok("found:$q")
            },
        )
        val tool = tools.first { it.name == SystemApiTools.SEARCH_CONTACTS }
        val result = tool.execute("""{"query":"мама"}""", ToolContext())
        assertEquals("мама", seen)
        assertTrue(result is ToolResult.Ok)
        assertEquals("found:мама", (result as ToolResult.Ok).output)
    }

    @Test
    fun mergeRegistry_appendsSystemAndExtra() {
        val builtin = BuiltinTools.defaultRegistry()
        val system = SystemApiTools.tools()
        val extra = listOf(
            AgentTool(
                name = "mcp_singularity_list_tasks",
                description = "list",
                sensitivity = ToolSensitivity.SAFE,
                parameters = kotlinx.serialization.json.buildJsonObject {
                    put("type", kotlinx.serialization.json.JsonPrimitive("object"))
                },
                execute = { _, _ -> ToolResult.Ok("ok") },
            ),
        )
        val merged = SystemApiTools.mergeRegistry(builtin, system, extra)
        assertNotNull(merged.get(SystemApiTools.SEARCH_CONTACTS))
        assertNotNull(merged.get("mcp_singularity_list_tasks"))
        assertNotNull(merged.get(BuiltinTools.OPEN_APP))
    }

    @Test
    fun prompts_documentApiMcpPriority() {
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("ПРИОРИТЕТ API/MCP"))
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("search_contacts"))
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("list_app_functions"))
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("execute_app_function"))
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("mcp_"))
        assertTrue(AgentSystemPrompts.EN.contains("API/MCP PRIORITY"))
        assertTrue(AgentSystemPrompts.EN.contains("send_sms"))
        assertTrue(AgentSystemPrompts.EN.contains("list_app_functions"))
        assertTrue(AgentSystemPrompts.EN.contains("execute_app_function"))
    }
}
