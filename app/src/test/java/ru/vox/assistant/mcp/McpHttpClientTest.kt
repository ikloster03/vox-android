package ru.vox.assistant.mcp

import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ru.vox.core.agent.ToolContext
import ru.vox.core.agent.ToolResult

class McpHttpClientTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun client(token: String? = null) =
        McpHttpClient(server.url("/mcp").toString(), "Authorization", token)

    private fun jsonResponse(body: String) = MockResponse()
        .setHeader("Content-Type", "application/json")
        .setBody(body)

    private fun sseResponse(body: String) = MockResponse()
        .setHeader("Content-Type", "text/event-stream")
        .setBody(body)

    private fun <T> McpResult<T>.ok(): T = when (this) {
        is McpResult.Ok -> value
        is McpResult.Err -> throw AssertionError("expected Ok, got $message")
    }

    @Test
    fun initializeSendsProtocolHeadersAndStoresSession() = runBlocking {
        server.enqueue(
            jsonResponse(
                """{"jsonrpc":"2.0","id":1,"result":{"protocolVersion":"2024-11-05",
                   "capabilities":{},"serverInfo":{"name":"demo","version":"0.1"}}}""",
            ).setHeader("Mcp-Session-Id", "sess-42"),
        )
        server.enqueue(MockResponse().setResponseCode(202))
        server.enqueue(jsonResponse("""{"jsonrpc":"2.0","id":2,"result":{"tools":[]}}"""))

        val c = client(token = "abc")
        val info = c.initialize().ok()
        assertEquals("demo", info.serverName)
        assertEquals("0.1", info.serverVersion)
        assertEquals("sess-42", c.sessionId)
        assertTrue(c.notifyInitialized() is McpResult.Ok)
        c.listTools().ok()

        val init = server.takeRequest()
        assertEquals("POST", init.method)
        assertEquals("application/json, text/event-stream", init.getHeader("Accept"))
        assertEquals("Bearer abc", init.getHeader("Authorization"))
        assertNull(init.getHeader("Mcp-Session-Id"))
        val initBody = Json.parseToJsonElement(init.body.readUtf8()).jsonObject
        assertEquals("2.0", initBody["jsonrpc"]!!.jsonPrimitive.content)
        assertEquals("initialize", initBody["method"]!!.jsonPrimitive.content)
        assertEquals(1, initBody["id"]!!.jsonPrimitive.content.toInt())
        val params = initBody["params"]!!.jsonObject
        assertEquals("2024-11-05", params["protocolVersion"]!!.jsonPrimitive.content)
        assertEquals("vox-android", params["clientInfo"]!!.jsonObject["name"]!!.jsonPrimitive.content)

        val notify = server.takeRequest()
        val notifyBody = Json.parseToJsonElement(notify.body.readUtf8()).jsonObject
        assertEquals("notifications/initialized", notifyBody["method"]!!.jsonPrimitive.content)
        assertFalse(notifyBody.containsKey("id"))
        assertEquals("sess-42", notify.getHeader("Mcp-Session-Id"))

        val list = server.takeRequest()
        assertEquals("sess-42", list.getHeader("Mcp-Session-Id"))
        assertEquals(2, Json.parseToJsonElement(list.body.readUtf8()).jsonObject["id"]!!.jsonPrimitive.content.toInt())
    }

    @Test
    fun listToolsJson() = runBlocking {
        server.enqueue(
            jsonResponse(
                """{"jsonrpc":"2.0","id":1,"result":{"tools":[
                  {"name":"search","description":"Search docs",
                   "inputSchema":{"type":"object","properties":{"q":{"type":"string"}},"required":["q"]}},
                  {"name":"ping"}
                ]}}""",
            ),
        )
        val tools = client().listTools().ok()
        assertEquals(listOf("search", "ping"), tools.map { it.name })
        assertEquals("Search docs", tools[0].description)
        val schema = Json.parseToJsonElement(tools[0].inputSchemaJson).jsonObject
        assertTrue(schema["properties"]!!.jsonObject.containsKey("q"))
        assertEquals(McpHttpClient.EMPTY_SCHEMA, tools[1].inputSchemaJson)
    }

    @Test
    fun listToolsSse() = runBlocking {
        server.enqueue(
            sseResponse(
                "event: message\n" +
                    "data: {\"jsonrpc\":\"2.0\",\"method\":\"notifications/progress\",\"params\":{}}\n\n" +
                    "event: message\n" +
                    "data: {\"jsonrpc\":\"2.0\",\"id\":1,\n" +
                    "data: \"result\":{\"tools\":[{\"name\":\"weather\",\"description\":\"W\"}]}}\n\n",
            ),
        )
        val tools = client().listTools().ok()
        assertEquals(listOf("weather"), tools.map { it.name })
    }

    @Test
    fun listToolsFollowsCursor() = runBlocking {
        server.enqueue(jsonResponse("""{"jsonrpc":"2.0","id":1,"result":{"tools":[{"name":"a"}],"nextCursor":"p2"}}"""))
        server.enqueue(jsonResponse("""{"jsonrpc":"2.0","id":2,"result":{"tools":[{"name":"b"}]}}"""))
        assertEquals(listOf("a", "b"), client().listTools().ok().map { it.name })
        server.takeRequest()
        val second = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertEquals("p2", second["params"]!!.jsonObject["cursor"]!!.jsonPrimitive.content)
    }

    @Test
    fun callToolSendsArgumentsAndJoinsText() = runBlocking {
        server.enqueue(
            jsonResponse(
                """{"jsonrpc":"2.0","id":1,"result":{"content":[
                  {"type":"text","text":"line1"},{"type":"text","text":"line2"}],"isError":false}}""",
            ),
        )
        val result = client().callTool("search", buildJsonObject { put("q", "kotlin") }).ok()
        assertEquals("line1\nline2", result.text)
        assertFalse(result.isError)

        val body = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertEquals("tools/call", body["method"]!!.jsonPrimitive.content)
        val params = body["params"]!!.jsonObject
        assertEquals("search", params["name"]!!.jsonPrimitive.content)
        assertEquals("kotlin", params["arguments"]!!.jsonObject["q"]!!.jsonPrimitive.content)
    }

    @Test
    fun callToolIsErrorFlag() = runBlocking {
        server.enqueue(
            jsonResponse("""{"jsonrpc":"2.0","id":1,"result":{"content":[{"type":"text","text":"boom"}],"isError":true}}"""),
        )
        val result = client().callTool("x", buildJsonObject {}).ok()
        assertTrue(result.isError)
        assertEquals("boom", result.text)
    }

    @Test
    fun jsonRpcErrorIsErr() = runBlocking {
        server.enqueue(jsonResponse("""{"jsonrpc":"2.0","id":1,"error":{"code":-32601,"message":"Method not found"}}"""))
        val r = client().listTools()
        assertTrue(r is McpResult.Err)
        assertTrue((r as McpResult.Err).message.contains("Method not found"))
    }

    @Test
    fun unauthorizedReturnsErrWithoutLeakingToken() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"bad token secret-xyz"}"""))
        val r = client(token = "secret-xyz").initialize()
        assertTrue(r is McpResult.Err)
        r as McpResult.Err
        assertEquals(401, r.httpCode)
        assertTrue(r.message.contains("401"))
        assertFalse(r.message.contains("secret-xyz"))
    }

    @Test
    fun networkErrorIsErr() = runBlocking {
        val url = server.url("/mcp").toString()
        server.shutdown()
        val r = McpHttpClient(url).initialize()
        assertTrue(r is McpResult.Err)
    }

    @Test
    fun customHeaderTokenSentVerbatim() = runBlocking {
        server.enqueue(jsonResponse("""{"jsonrpc":"2.0","id":1,"result":{"tools":[]}}"""))
        McpHttpClient(server.url("/mcp").toString(), "X-Api-Key", "k1").listTools().ok()
        val req = server.takeRequest()
        assertEquals("k1", req.getHeader("X-Api-Key"))
        assertNull(req.getHeader("Authorization"))
    }

    @Test
    fun probeAndCacheUpdatesStoreAndExecutorCallsTool() = runBlocking {
        val store = McpServerStore(File(tmp.root, McpServerStore.FILE_NAME), InMemoryMcpSecrets())
        val meta = store.upsert(McpServerMeta("s1", "Docs", server.url("/mcp").toString()), token = "tok")

        server.enqueue(jsonResponse("""{"jsonrpc":"2.0","id":1,"result":{"protocolVersion":"2024-11-05"}}"""))
        server.enqueue(MockResponse().setResponseCode(202))
        server.enqueue(jsonResponse("""{"jsonrpc":"2.0","id":2,"result":{"tools":[{"name":"search"}]}}"""))
        val probe = McpToolBridge.probeAndCache(store, meta.id)
        assertTrue(probe is McpResult.Ok)
        assertEquals(McpStatus.CONNECTED, store.get("s1")!!.lastStatus)
        assertEquals(listOf("search"), store.get("s1")!!.cachedTools.map { it.name })

        val executor = McpToolExecutor(store)
        val tool = McpToolBridge.buildTools(store.enabledServers(), executor.invoker).single()
        assertEquals("mcp_docs_search", tool.name)

        server.enqueue(jsonResponse("""{"jsonrpc":"2.0","id":1,"result":{}}"""))
        server.enqueue(MockResponse().setResponseCode(202))
        server.enqueue(jsonResponse("""{"jsonrpc":"2.0","id":2,"result":{"content":[{"type":"text","text":"found"}]}}"""))
        val result = tool.execute("""{"q":"a"}""", ToolContext())
        assertEquals(ToolResult.Ok("found"), result)
        assertEquals(ToolResult.Err("Некорректные аргументы для search"), tool.execute("[1]", ToolContext()))
    }

    @Test
    fun probeFailureMarksError() = runBlocking {
        val store = McpServerStore(File(tmp.root, McpServerStore.FILE_NAME), InMemoryMcpSecrets())
        store.upsert(McpServerMeta("s1", "Docs", server.url("/mcp").toString()))
        server.enqueue(MockResponse().setResponseCode(401))
        val r = McpToolBridge.probeAndCache(store, "s1")
        assertTrue(r is McpResult.Err)
        assertEquals(McpStatus.ERROR, store.get("s1")!!.lastStatus)
        assertTrue(store.get("s1")!!.lastError!!.contains("401"))
    }
}
