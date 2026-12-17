package ru.vox.core.agent

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.core.llm.ChatMessage
import ru.vox.core.llm.LlmProvider
import ru.vox.core.llm.LlmRequest
import ru.vox.core.llm.LlmResponse
import ru.vox.core.llm.LlmResult
import ru.vox.core.llm.ToolCall
import ru.vox.core.llm.ToolFunctionCall

class AgentOrchestratorTest {

    @Test
    fun executesSafeToolWithoutConfirmation() = runBlocking {
        var opened: String? = null
        val registry = BuiltinTools.defaultRegistry(
            openApp = { pkg ->
                opened = pkg
                ToolResult.Ok("opened:$pkg")
            },
        )
        val llm = ScriptedLlm(
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        content = null,
                        toolCalls = listOf(
                            ToolCall(
                                id = "1",
                                function = ToolFunctionCall(
                                    name = BuiltinTools.OPEN_APP,
                                    arguments = """{"package":"org.telegram.messenger"}""",
                                ),
                            ),
                        ),
                    ),
                ),
            ),
        )
        val orchestrator = AgentOrchestrator(llm, registry)
        val result = orchestrator.handleUserText("открой телеграм")
        assertEquals("opened:org.telegram.messenger", result.assistantText)
        assertEquals("org.telegram.messenger", opened)
        assertFalse(result.awaitingConfirmation)
    }

    @Test
    fun sensitiveToolRequiresThenExecutesOnConfirm() = runBlocking {
        var sent: Pair<String, String>? = null
        val registry = BuiltinTools.defaultRegistry(
            sendTelegram = { chat, text ->
                sent = chat to text
                ToolResult.Ok("sent")
            },
        )
        val llm = ScriptedLlm(
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        toolCalls = listOf(
                            ToolCall(
                                id = "2",
                                function = ToolFunctionCall(
                                    name = BuiltinTools.SEND_TELEGRAM_MESSAGE,
                                    arguments = """{"chat":"Мама","text":"Я дома"}""",
                                ),
                            ),
                        ),
                    ),
                ),
            ),
        )
        val orchestrator = AgentOrchestrator(llm, registry)

        val pending = orchestrator.handleUserText("напиши маме что я дома")
        assertTrue(pending.awaitingConfirmation)
        assertTrue(pending.confirmationSummary!!.contains("send_telegram_message"))

        val confirmed = orchestrator.handleUserText("да")
        assertEquals("Готово: sent", confirmed.assistantText)
        assertEquals("Мама" to "Я дома", sent)
    }

    @Test
    fun returnsPlainAssistantText() = runBlocking {
        val llm = ScriptedLlm(
            LlmResult.Success(
                LlmResponse(message = ChatMessage(role = "assistant", content = "Привет!")),
            ),
        )
        val result = AgentOrchestrator(llm).handleUserText("привет")
        assertEquals("Привет!", result.assistantText)
    }

    private class ScriptedLlm(
        private vararg val results: LlmResult,
    ) : LlmProvider {
        override val id: String = "scripted"
        private var index = 0

        override suspend fun complete(request: LlmRequest): LlmResult {
            val result = results.getOrElse(index) { results.last() }
            index += 1
            return result
        }
    }
}
