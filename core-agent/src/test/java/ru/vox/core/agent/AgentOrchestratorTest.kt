package ru.vox.core.agent

import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
            // step 1: tool call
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
            // step 2: natural language after tool
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(role = "assistant", content = "Открываю Телеграм."),
                ),
            ),
        )
        val orchestrator = AgentOrchestrator(llm, registry)
        val result = orchestrator.handleUserText("открой телеграм")
        assertEquals("Открываю Телеграм.", result.assistantText)
        assertEquals("org.telegram.messenger", opened)
        assertFalse(result.awaitingConfirmation)
    }

    @Test
    fun callContactIsSafeAndDoesNotNeedConfirmation() = runBlocking {
        var called: String? = null
        val registry = BuiltinTools.defaultRegistry(
            callContact = { name ->
                called = name
                ToolResult.Ok("Звоню: $name")
            },
        )
        val llm = ScriptedLlm(
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        toolCalls = listOf(
                            ToolCall(
                                id = "c1",
                                function = ToolFunctionCall(
                                    name = BuiltinTools.CALL_CONTACT,
                                    arguments = """{"name_or_number":"мама"}""",
                                ),
                            ),
                        ),
                    ),
                ),
            ),
            LlmResult.Success(
                LlmResponse(message = ChatMessage(role = "assistant", content = "Звоню маме.")),
            ),
        )
        val result = AgentOrchestrator(llm, registry).handleUserText("позвони маме")
        assertEquals("мама", called)
        assertFalse(result.awaitingConfirmation)
        assertEquals("Звоню маме.", result.assistantText)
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

        val confirmed = orchestrator.handleUserText("подтверждаю")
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

    @Test
    fun reactLoopFeedsToolResultBackAndAvoidsRawJsonDump() = runBlocking {
        val screenJson =
            """[{"id":1,"cls":"View","packageName":"com.android.settings","text":"Wi‑Fi"}]""" +
                "x".repeat(80)
        val registry = BuiltinTools.defaultRegistry(
            readScreen = { ToolResult.Ok(screenJson) },
        )
        val llm = ScriptedLlm(
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        toolCalls = listOf(
                            ToolCall(
                                id = "r1",
                                function = ToolFunctionCall(
                                    name = BuiltinTools.READ_SCREEN,
                                    arguments = "{}",
                                ),
                            ),
                        ),
                    ),
                ),
            ),
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        content = "На экране открыты настройки, виден пункт Wi‑Fi.",
                    ),
                ),
            ),
        )
        val history = mutableListOf<ChatMessage>()
        val result = AgentOrchestrator(llm, registry).handleUserText("что на экране?", history = history)
        assertEquals("На экране открыты настройки, виден пункт Wi‑Fi.", result.assistantText)
        assertFalse(result.assistantText!!.contains("\"cls\""))
        assertTrue(history.any { it.role == "tool" && it.content!!.contains("Wi") })
        assertTrue(history.count { it.role == "assistant" } >= 2)
    }

    @Test
    fun injectsCurrentTimeAndMemoryIntoSystemPrompt() = runBlocking {
        val fixed = ZonedDateTime.of(2026, 3, 17, 14, 26, 0, 0, ZoneId.of("Europe/Moscow"))
        var captured: List<ChatMessage>? = null
        val llm = object : LlmProvider {
            override val id: String = "capture"
            override suspend fun complete(request: LlmRequest): LlmResult {
                captured = request.messages
                return LlmResult.Success(
                    LlmResponse(message = ChatMessage(role = "assistant", content = "ок")),
                )
            }
        }
        val orchestrator = AgentOrchestrator(
            llm = llm,
            memoryFactsProvider = { listOf("жена Надя") },
            clock = { fixed },
        )
        orchestrator.handleUserText("привет")
        val system = captured!!.first { it.role == "system" }.content!!
        assertTrue(system.contains("14:26"))
        assertTrue(system.contains("жена Надя"))
        assertTrue(system.contains("вторник") || system.contains("2026"))
    }

    @Test
    fun usesConversationHistoryForFollowUps() = runBlocking {
        val llm = ScriptedLlm(
            LlmResult.Success(
                LlmResponse(message = ChatMessage(role = "assistant", content = "Её зовут Надя.")),
            ),
        )
        val history = mutableListOf(
            ChatMessage(role = "user", content = "запомни, жена Надя"),
            ChatMessage(role = "assistant", content = "Запомнил."),
        )
        val result = AgentOrchestrator(llm).handleUserText("как зовут жену?", history = history)
        assertEquals("Её зовут Надя.", result.assistantText)
        assertTrue(history.any { it.content?.contains("как зовут жену") == true })
        assertNotNull(history.firstOrNull { it.role == "system" })
    }

    @Test
    fun getCurrentTimeToolWorks() = runBlocking {
        val registry = BuiltinTools.defaultRegistry()
        val llm = ScriptedLlm(
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        toolCalls = listOf(
                            ToolCall(
                                id = "t1",
                                function = ToolFunctionCall(
                                    name = BuiltinTools.GET_CURRENT_TIME,
                                    arguments = "{}",
                                ),
                            ),
                        ),
                    ),
                ),
            ),
            LlmResult.Success(
                LlmResponse(message = ChatMessage(role = "assistant", content = "Сейчас около двух.")),
            ),
        )
        val result = AgentOrchestrator(llm, registry).handleUserText("сколько времени?")
        assertEquals("Сейчас около двух.", result.assistantText)
        assertTrue(result.toolOutputs.any { it.contains("Сейчас") || it.contains("Часовой") })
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
