package ru.vox.core.agent

import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.core.llm.ChatMessage
import ru.vox.core.llm.FallbackLlmRouter
import ru.vox.core.llm.LlmProvider
import ru.vox.core.llm.LlmRequest
import ru.vox.core.llm.LlmResponse
import ru.vox.core.llm.LlmResult
import ru.vox.core.llm.ToolCall
import ru.vox.core.llm.ToolFunctionCall

class ToolDispatchContractTest {
    @Test
    fun orderedDescriptorsMatchPreExtractionRegistry() {
        val schema = BuiltinTools.defaultRegistry().all().joinToString("\n") {
            "${it.name}|${it.sensitivity}|${it.description}|${it.parameters}"
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(schema.toByteArray())
        assertEquals(
            "b573bcd01529368dc8a9f8b5ca04012f7c6ce8f1089f95b236b5347e4ce8ccea",
            digest.joinToString("") { "%02x".format(it) },
        )
    }

    @Test
    fun duplicateAcrossGroupsFailsBeforeExecution() {
        var calls = 0
        val open = NavigationTools.openApp {
            calls++
            ToolResult.Ok(it)
        }
        val call = MessagingTools.callContact {
            calls++
            ToolResult.Ok(it)
        }
        val failure = assertThrows(IllegalArgumentException::class.java) {
            ToolRegistry(listOf(open, call.copy(name = open.name)))
        }
        assertTrue(failure.message.orEmpty().contains(open.name))
        assertEquals(0, calls)
    }

    @Test
    fun fallbackPreservesRequestAndPromptsOnceBeforeSensitiveExecution() = runBlocking {
        val primary = Provider(LlmResult.Failure("offline", isNetworkError = true))
        val fallback = Provider(requestTool("forget_fact", """{"query":"жена"}"""))
        val forgotten = mutableListOf<String>()
        val registry = BuiltinTools.defaultRegistry(
            forgetFact = {
                forgotten += it
                ToolResult.Ok("forgot:$it")
            },
        )
        val agent = AgentOrchestrator(FallbackLlmRouter(primary, fallback), registry)
        val pending = agent.handleUserText("забудь факт про жену")
        assertTrue(pending.awaitingConfirmation)
        assertTrue(forgotten.isEmpty())
        val result = agent.handleUserText("подтверждаю")
        assertEquals(AgentTurnOutcome.Completed, result.outcome)
        assertEquals("Готово: forgot:жена", result.assistantText)
        assertEquals(listOf("жена"), forgotten)
        assertFalse(agent.hasPendingConfirmation())
        assertEquals(primary.requests.single(), fallback.requests.single())
    }

    @Test
    fun budgetStopsFurtherProviderCalls() = runBlocking {
        val provider = Provider(requestTool("open_app", """{"package":"example"}"""))
        val agent = AgentOrchestrator(provider, maxReactSteps = 1)
        val result = agent.handleUserText("открой приложение")
        assertEquals(AgentTurnOutcome.Exhausted, result.outcome)
        assertEquals(listOf("open_app"), result.toolsUsed)
        assertEquals(1, provider.requests.size)
    }

    private fun requestTool(name: String, args: String): LlmResult {
        val call = ToolCall("1", function = ToolFunctionCall(name, args))
        return LlmResult.Success(
            LlmResponse(ChatMessage(role = "assistant", toolCalls = listOf(call))),
        )
    }

    private class Provider(private val result: LlmResult) : LlmProvider {
        override val id = "mock"
        val requests = mutableListOf<LlmRequest>()

        override suspend fun complete(request: LlmRequest): LlmResult {
            requests += request
            return result
        }
    }
}
