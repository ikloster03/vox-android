package ru.vox.assistant.mcp

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.core.agent.ToolResult
import ru.vox.core.agent.ToolSensitivity

class McpToolNamespaceTest {

    @Test
    fun slugifiesServerName() {
        assertEquals("mcp_my_github_server_search", mcpToolNamespace("My GitHub-Server!", "search"))
        assertEquals("mcp_home_assistant_turn_on", mcpToolNamespace("  Home   Assistant ", "turn_on"))
        assertEquals("mcp_srv_1_x", mcpToolNamespace("__SRV__1__", "x"))
    }

    @Test
    fun emptyOrNonLatinNameFallsBackToServer() {
        assertEquals("mcp_server_ping", mcpToolNamespace("Сервер", "ping"))
        assertEquals("mcp_server_ping", mcpToolNamespace("", "ping"))
    }

    @Test
    fun sanitizesToolName() {
        assertEquals("mcp_s_get_issue", mcpToolNamespace("s", "get.issue"))
        assertEquals("mcp_s_get-issue", mcpToolNamespace("s", "get-issue"))
        assertTrue(isMcpToolName(mcpToolNamespace("s", "t")))
    }

    @Test
    fun bridgeBuildsSafeToolsOnlyForEnabledServers() {
        val servers = listOf(
            McpServerMeta(
                id = "a1",
                name = "Docs",
                url = "https://docs.example.com/mcp",
                cachedTools = listOf(
                    McpCachedTool(
                        "search",
                        "Search docs",
                        """{"type":"object","properties":{"q":{"type":"string"}}}""",
                    ),
                    McpCachedTool("broken", "", "not json"),
                ),
            ),
            McpServerMeta(
                id = "b2",
                name = "Off",
                url = "https://off.example.com",
                enabled = false,
                cachedTools = listOf(McpCachedTool("x")),
            ),
        )
        val tools = McpToolBridge.buildTools(servers) { _, _, _ -> ToolResult.Ok("") }
        assertEquals(listOf("mcp_docs_search", "mcp_docs_broken"), tools.map { it.name })
        assertTrue(tools.all { it.sensitivity == ToolSensitivity.SAFE })
        assertEquals("object", tools[0].parameters["type"]!!.jsonPrimitive.content)
        assertTrue(tools[0].parameters["properties"]!!.jsonObject.containsKey("q"))
        assertEquals(JsonObject(emptyMap()), tools[1].parameters["properties"])
    }

    @Test
    fun bridgeDisambiguatesCollidingNames() {
        val servers = listOf(
            McpServerMeta("id-one", "Same", "https://a", cachedTools = listOf(McpCachedTool("t"))),
            McpServerMeta("id-two", "Same", "https://b", cachedTools = listOf(McpCachedTool("t"))),
        )
        val names = McpToolBridge.buildTools(servers) { _, _, _ -> ToolResult.Ok("") }.map { it.name }
        assertEquals(listOf("mcp_same_t", "mcp_id_two_t"), names)
    }

    @Test
    fun schemaWithoutTypeKeepsProperties() {
        val schema = McpToolBridge.parseSchema("""{"properties":{"q":{"type":"string"}}}""")
        assertEquals("object", schema["type"]!!.jsonPrimitive.content)
        assertTrue(schema["properties"]!!.jsonObject.containsKey("q"))
    }
}
