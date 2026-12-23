package ru.vox.core.llm

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class OpenAiCompatibleProviderTest {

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

    @Test
    fun normalize_appendsV1AndTrims() {
        val normalized = LlmConfig.normalize(
            LlmConfig(
                baseUrl = " https://api.deepseek.com ",
                model = "  deepseek-chat  ",
                apiKey = " key ",
                extraHeaders = mapOf(" X-Custom " to " value "),
            ),
        )
        assertEquals("https://api.deepseek.com/v1", normalized.baseUrl)
        assertEquals("deepseek-chat", normalized.model)
        assertEquals("key", normalized.apiKey)
        assertEquals(mapOf("X-Custom" to "value"), normalized.extraHeaders)
    }

    @Test
    fun normalize_keepsExistingV1() {
        val normalized = LlmConfig.normalize(
            LlmConfig(baseUrl = "https://api.openai.com/v1/"),
        )
        assertEquals("https://api.openai.com/v1", normalized.baseUrl)
    }

    @Test
    fun complete_parsesNativeToolCalls() = runBlocking {
        val body = """
            {
              "id": "chatcmpl-1",
              "choices": [{
                "index": 0,
                "finish_reason": "tool_calls",
                "message": {
                  "role": "assistant",
                  "content": null,
                  "tool_calls": [{
                    "id": "call_1",
                    "type": "function",
                    "function": {
                      "name": "open_app",
                      "arguments": "{\"package\":\"org.telegram.messenger\"}"
                    }
                  }]
                }
              }]
            }
        """.trimIndent()
        server.enqueue(MockResponse().setBody(body).setResponseCode(200))

        val provider = OpenAiCompatibleProvider(
            config = LlmConfig(
                baseUrl = server.url("/v1").toString().trimEnd('/'),
                model = "deepseek-chat",
                apiKey = "test-key",
            ),
        )

        val result = provider.complete(
            LlmRequest(messages = listOf(ChatMessage(role = "user", content = "открой телеграм"))),
        )

        assertTrue(result is LlmResult.Success)
        val success = result as LlmResult.Success
        val tools = success.response.message.toolCalls
        assertNotNull(tools)
        assertEquals(1, tools!!.size)
        assertEquals("open_app", tools[0].function.name)
        assertTrue(tools[0].function.arguments.contains("telegram"))
    }

    @Test
    fun complete_parsesJsonInTextFallback() = runBlocking {
        val body = """
            {
              "choices": [{
                "message": {
                  "role": "assistant",
                  "content": "Сейчас открою.\n```json\n{\"name\":\"read_screen\",\"arguments\":{}}\n```"
                },
                "finish_reason": "stop"
              }]
            }
        """.trimIndent()
        server.enqueue(MockResponse().setBody(body).setResponseCode(200))

        val provider = OpenAiCompatibleProvider(
            config = LlmConfig(baseUrl = server.url("/v1").toString().trimEnd('/')),
        )

        val result = provider.complete(
            LlmRequest(messages = listOf(ChatMessage(role = "user", content = "что на экране?"))),
        )

        assertTrue(result is LlmResult.Success)
        val tools = (result as LlmResult.Success).response.message.toolCalls
        assertNotNull(tools)
        assertEquals("read_screen", tools!![0].function.name)
    }

    @Test
    fun complete_marksNetworkErrors() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(503).setBody("unavailable"))

        val provider = OpenAiCompatibleProvider(
            config = LlmConfig(baseUrl = server.url("/v1").toString().trimEnd('/')),
        )
        val result = provider.complete(
            LlmRequest(messages = listOf(ChatMessage(role = "user", content = "hi"))),
        )
        assertTrue(result is LlmResult.Failure)
        assertTrue((result as LlmResult.Failure).isNetworkError)
    }

    @Test
    fun toolCallParser_parsesToolCallsArrayWrapper() {
        val tools = ToolCallParser.parseFromText(
            """{"tool_calls":[{"name":"ui_action","arguments":{"action":"click","node":3}}]}""",
        )
        assertEquals(1, tools.size)
        assertEquals("ui_action", tools[0].function.name)
        assertTrue(tools[0].function.arguments.contains("click"))
    }

    @Test
    fun chatCompletionRequest_encodesToolTypeFunction() {
        val request = ChatCompletionRequest(
            model = "deepseek-chat",
            messages = listOf(ChatMessage(role = "user", content = "hi")),
            tools = listOf(
                ToolDefinition(
                    function = ToolFunctionSpec(
                        name = "open_app",
                        description = "Open an app",
                        parameters = buildJsonObject {
                            put("type", "object")
                        },
                    ),
                ),
            ),
            toolChoice = null,
            temperature = null,
        )
        val body = OpenAiCompatibleProvider.requestJson().encodeToString(request)
        assertTrue(
            "tools[0].type must be emitted as \"function\", got: $body",
            body.contains("\"type\":\"function\""),
        )
        assertTrue(body.contains("\"tools\""))
        // Null optional fields must stay omitted for strict OpenAI-compatible endpoints.
        assertTrue(!body.contains("\"tool_choice\""))
        assertTrue(!body.contains("\"max_tokens\""))
    }

    @Test
    fun complete_sendsToolTypeFunctionInRequestBody() = runBlocking {
        server.enqueue(
            MockResponse()
                .setBody("""{"choices":[{"message":{"role":"assistant","content":"ok"}}]}""")
                .setResponseCode(200),
        )
        val provider = OpenAiCompatibleProvider(
            config = LlmConfig(baseUrl = server.url("/v1").toString().trimEnd('/')),
        )
        provider.complete(
            LlmRequest(
                messages = listOf(ChatMessage(role = "user", content = "hi")),
                tools = listOf(
                    ToolDefinition(
                        function = ToolFunctionSpec(
                            name = "read_screen",
                            description = "Read screen",
                            parameters = JsonObject(emptyMap()),
                        ),
                    ),
                ),
            ),
        )
        val recorded = server.takeRequest().body.readUtf8()
        assertTrue(
            "Request body must include tools[0].type=function, got: $recorded",
            recorded.contains("\"type\":\"function\""),
        )
    }

    @Test
    fun testConnection_successReportsLatency() = runBlocking {
        server.enqueue(
            MockResponse()
                .setBody("""{"choices":[{"message":{"role":"assistant","content":"p"}}]}""")
                .setResponseCode(200),
        )
        val provider = OpenAiCompatibleProvider(
            config = LlmConfig(
                baseUrl = server.url("/v1").toString().trimEnd('/'),
                model = "deepseek-chat",
                apiKey = "test-key",
            ),
        )
        val result = provider.testConnection()
        assertTrue(result is LlmConnectionCheckResult.Success)
        assertTrue((result as LlmConnectionCheckResult.Success).latencyMs >= 0L)

        val recorded = server.takeRequest()
        assertEquals("Bearer test-key", recorded.getHeader("Authorization"))
        val body = recorded.body.readUtf8()
        assertTrue(body.contains("\"max_tokens\":1"))
        assertTrue(body.contains("\"ping\""))
        assertTrue(!body.contains("\"tools\""))
    }

    @Test
    fun testConnection_http401ReturnsClearError() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"invalid_api_key"}"""))
        val provider = OpenAiCompatibleProvider(
            config = LlmConfig(baseUrl = server.url("/v1").toString().trimEnd('/')),
        )
        val result = provider.testConnection()
        assertTrue(result is LlmConnectionCheckResult.Failure)
        val failure = result as LlmConnectionCheckResult.Failure
        assertEquals(401, failure.httpStatus)
        assertTrue(failure.message.contains("HTTP 401"))
        assertTrue(failure.message.contains("API-ключ") || failure.message.contains("invalid_api_key"))
    }

    @Test
    fun testConnection_http422IncludesSnippet() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(422).setBody("""{"error":"model not found"}"""))
        val provider = OpenAiCompatibleProvider(
            config = LlmConfig(baseUrl = server.url("/v1").toString().trimEnd('/')),
        )
        val result = provider.testConnection()
        assertTrue(result is LlmConnectionCheckResult.Failure)
        val failure = result as LlmConnectionCheckResult.Failure
        assertEquals(422, failure.httpStatus)
        assertTrue(failure.message.contains("HTTP 422"))
        assertTrue(failure.message.contains("model not found"))
    }

    @Test
    fun humanizeHttpError_mapsCommonStatuses() {
        assertTrue(OpenAiCompatibleProvider.humanizeHttpError(403, "").contains("API-ключ"))
        assertTrue(OpenAiCompatibleProvider.humanizeHttpError(404, "nope").contains("Base URL"))
        assertTrue(!OpenAiCompatibleProvider.humanizeHttpError(418, "teapot").contains("API-ключ"))
    }

    @Test
    fun complete_fallsBackToAutoWhenRequiredToolChoiceRejected() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(400)
                .setBody("""{"error":"tool_choice required is not supported"}"""),
        )
        server.enqueue(
            MockResponse()
                .setBody("""{"choices":[{"message":{"role":"assistant","content":"ok"}}]}""")
                .setResponseCode(200),
        )
        val provider = OpenAiCompatibleProvider(
            config = LlmConfig(baseUrl = server.url("/v1").toString().trimEnd('/')),
        )
        val result = provider.complete(
            LlmRequest(
                messages = listOf(ChatMessage(role = "user", content = "Отмени будильник")),
                tools = listOf(
                    ToolDefinition(
                        function = ToolFunctionSpec(
                            name = "open_app",
                            description = "Open",
                            parameters = JsonObject(emptyMap()),
                        ),
                    ),
                ),
                toolChoice = "required",
            ),
        )
        assertTrue(result is LlmResult.Success)
        val first = server.takeRequest().body.readUtf8()
        val second = server.takeRequest().body.readUtf8()
        assertTrue(first.contains("\"tool_choice\":\"required\""))
        assertTrue(second.contains("\"tool_choice\":\"auto\""))
    }
}
