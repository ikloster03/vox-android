package ru.vox.core.llm

import kotlinx.coroutines.runBlocking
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
}
