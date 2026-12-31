package ru.vox.core.agent

import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.supervisorScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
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
            // Must NOT be consumed — successful call_contact terminates ReAct.
            LlmResult.Success(
                LlmResponse(message = ChatMessage(role = "assistant", content = "Звоню маме.")),
            ),
        )
        val result = AgentOrchestrator(llm, registry).handleUserText("позвони маме")
        assertEquals("мама", called)
        assertFalse(result.awaitingConfirmation)
        assertEquals("Звоню: мама", result.assistantText)
        assertTrue(result.voiceCallHandoff)
        assertEquals(1, llm.completionCount)
    }

    @Test
    fun successfulCallContact_terminatesWithoutExtraLlmRoundTrip() = runBlocking {
        val registry = BuiltinTools.defaultRegistry(
            callContact = { name ->
                ToolResult.Ok("Звоню: $name (+79644260212).")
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
                                    arguments = """{"name_or_number":"Жена"}""",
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
                        content = "THIS MUST NOT BE USED — hung LLM reply",
                    ),
                ),
            ),
        )
        val history = mutableListOf<ChatMessage>()
        val result = AgentOrchestrator(llm, registry).handleUserText(
            "Позвони моей жене",
            history = history,
        )
        assertEquals("Звоню: Жена (+79644260212).", result.assistantText)
        assertTrue(result.voiceCallHandoff)
        assertTrue(result.toolsUsed.contains(BuiltinTools.CALL_CONTACT))
        assertEquals(1, llm.completionCount)
        assertTrue(history.any { it.role == "assistant" && it.content == result.assistantText })
    }

    @Test
    fun failedCallContact_isNotTerminal_letsLlmRecover() = runBlocking {
        val registry = BuiltinTools.defaultRegistry(
            callContact = {
                ToolResult.Err("Нет доступа к контактам. Разрешите «Контакты» в разделе Настройка Vox.")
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
                                    arguments = """{"name_or_number":"жена"}""",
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
                        content = "Нужно разрешение на контакты в настройках Vox.",
                    ),
                ),
            ),
        )
        val result = AgentOrchestrator(llm, registry).handleUserText("позвони жене")
        assertFalse(result.voiceCallHandoff)
        assertEquals("Нужно разрешение на контакты в настройках Vox.", result.assistantText)
        assertEquals(2, llm.completionCount)
        assertTrue(result.toolsUsed.contains(BuiltinTools.CALL_CONTACT))
        assertTrue(result.toolOutputs.any { it.contains("error:") })
    }

    @Test
    fun explicitTelegramSend_runsWithoutConfirmation() = runBlocking {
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
            LlmResult.Success(
                LlmResponse(message = ChatMessage(role = "assistant", content = "Отправил маме.")),
            ),
        )
        val result = AgentOrchestrator(llm, registry)
            .handleUserText("отправь маме в телеграм что я дома")
        assertFalse(result.awaitingConfirmation)
        assertEquals("Мама" to "Я дома", sent)
        assertEquals("Отправил маме.", result.assistantText)
    }

    @Test
    fun forgetFact_requiresThenExecutesOnConfirm() = runBlocking {
        var forgotten: String? = null
        val registry = BuiltinTools.defaultRegistry(
            forgetFact = { query ->
                forgotten = query
                ToolResult.Ok("forgot:$query")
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
                                    name = BuiltinTools.FORGET_FACT,
                                    arguments = """{"query":"жена"}""",
                                ),
                            ),
                        ),
                    ),
                ),
            ),
        )
        val orchestrator = AgentOrchestrator(llm, registry)

        val pending = orchestrator.handleUserText("забудь факт про жену")
        assertTrue(pending.awaitingConfirmation)
        assertNotNull(pending.confirmationSummary)
        assertFalse(pending.confirmationSummary!!.contains("forget_fact"))
        assertTrue(pending.assistantText!!.startsWith("Подтвердите действие:"))

        val confirmed = orchestrator.handleUserText("подтверждаю")
        assertEquals("Готово: forgot:жена", confirmed.assistantText)
        assertEquals("жена", forgotten)
    }

    @Test
    fun sensitiveDelete_refusalDropsPendingWithoutRunningTool() = runBlocking {
        var forgotten: String? = null
        val registry = BuiltinTools.defaultRegistry(
            forgetFact = { query ->
                forgotten = query
                ToolResult.Ok("forgot:$query")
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
                                    name = BuiltinTools.FORGET_FACT,
                                    arguments = """{"query":"жена"}""",
                                ),
                            ),
                        ),
                    ),
                ),
            ),
        )
        val orchestrator = AgentOrchestrator(llm, registry)
        val pending = orchestrator.handleUserText("забудь факт про жену")
        assertTrue(pending.awaitingConfirmation)

        for (refusal in listOf("нет, не делай", "не подтверждаю", "do not confirm")) {
            val orch = AgentOrchestrator(llm, registry)
            orch.handleUserText("забудь факт про жену")
            forgotten = null
            val denied = orch.handleUserText(refusal)
            assertEquals(AgentUserCopy.cancelled(AgentLocale.RU), denied.assistantText)
            assertFalse(denied.awaitingConfirmation)
            assertTrue(denied.toolsUsed.isEmpty())
            assertNull(forgotten)
        }
    }

    @Test
    fun sensitiveDelete_daKonechno_authorizesOnlyOnce() = runBlocking {
        var forgetCount = 0
        val registry = BuiltinTools.defaultRegistry(
            forgetFact = { query ->
                forgetCount++
                ToolResult.Ok("forgot:$query")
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
                                    name = BuiltinTools.FORGET_FACT,
                                    arguments = """{"query":"жена"}""",
                                ),
                            ),
                        ),
                    ),
                ),
            ),
            // Second «да, конечно» is a normal turn — model replies without tools.
            LlmResult.Success(
                LlmResponse(message = ChatMessage(role = "assistant", content = "Чем помочь?")),
            ),
        )
        val orchestrator = AgentOrchestrator(llm, registry)
        assertTrue(orchestrator.handleUserText("забудь факт про жену").awaitingConfirmation)
        val first = orchestrator.handleUserText("да, конечно")
        assertEquals(1, forgetCount)
        assertFalse(first.awaitingConfirmation)
        val second = orchestrator.handleUserText("да, конечно")
        assertEquals(1, forgetCount)
        assertTrue(second.toolsUsed.isEmpty())
    }

    @Test
    fun sensitiveDelete_ambiguousKeepsPendingAndRepeatsSummary() = runBlocking {
        var forgotten: String? = null
        val registry = BuiltinTools.defaultRegistry(
            forgetFact = { query ->
                forgotten = query
                ToolResult.Ok("forgot:$query")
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
                                    name = BuiltinTools.FORGET_FACT,
                                    arguments = """{"query":"жена"}""",
                                ),
                            ),
                        ),
                    ),
                ),
            ),
        )
        val orchestrator = AgentOrchestrator(llm, registry)
        val pending = orchestrator.handleUserText("забудь факт про жену")
        val summary = pending.confirmationSummary
        assertNotNull(summary)

        val ambiguous = orchestrator.handleUserText("отправь сообщение маме да")
        assertTrue(ambiguous.awaitingConfirmation)
        assertEquals(summary, ambiguous.confirmationSummary)
        assertTrue(ambiguous.assistantText!!.contains(summary!!))
        assertNull(forgotten)
        assertTrue(ambiguous.toolsUsed.isEmpty())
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
        val fixed = ZonedDateTime.of(2026, 3, 17, 14, 26, 0, 0, ZoneId.of("Europe/Moscow"))
        var llmCalls = 0
        val llm = object : LlmProvider {
            override val id: String = "unused"
            override suspend fun complete(request: LlmRequest): LlmResult {
                llmCalls += 1
                fail("time fast-path must not call the LLM")
                error("unreachable")
            }
        }
        val result = AgentOrchestrator(
            llm = llm,
            registry = BuiltinTools.defaultRegistry(
                getCurrentTime = {
                    ToolResult.Ok(CurrentTimeFormatter.formatForTool(fixed))
                },
            ),
            clock = { fixed },
        ).handleUserText("сколько времени?")
        assertEquals(0, llmCalls)
        assertTrue(result.toolsUsed.contains(BuiltinTools.GET_CURRENT_TIME))
        assertTrue(result.assistantText!!.contains("14:26"))
        assertTrue(result.assistantText!!.contains("Сейчас"))
        assertNull(result.error)
        assertFalse(result.stalled)
        assertFalse(result.stepBudgetExhausted)
        // Plan/ActionStep complete via explicit outcome — not via recordActionMemory.
        assertEquals(AgentTurnOutcome.Completed, result.outcome)
        assertTrue(result.outcome.marksPlanCompleted)
    }

    @Test
    fun retriesCallContactWhenLlmHallucinatesWithoutTool() = runBlocking {
        var called: String? = null
        val registry = BuiltinTools.defaultRegistry(
            callContact = { name ->
                called = name
                ToolResult.Ok("Звоню: $name")
            },
        )
        val llm = ScriptedLlm(
            // step 1: hallucinated text, tools=[]
            LlmResult.Success(
                LlmResponse(message = ChatMessage(role = "assistant", content = "Звоню маме.")),
            ),
            // corrective retry: real tool call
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
        val history = mutableListOf(
            ChatMessage(role = "user", content = "Позвони маме"),
            ChatMessage(
                role = "assistant",
                content = "Звоню маме.\n[tools_used: call_contact]",
            ),
        )
        val result = AgentOrchestrator(llm, registry).handleUserText("Позвони маме", history = history)
        assertEquals("мама", called)
        // Successful call_contact ends the turn with the tool confirmation (no 3rd LLM call).
        assertEquals("Звоню: мама", result.assistantText)
        assertTrue(result.voiceCallHandoff)
        assertTrue(result.toolsUsed.contains(BuiltinTools.CALL_CONTACT))
        assertTrue(history.any { it.content == CallActionHeuristics.CALL_TOOL_REMINDER })
        // Legacy tags must be stripped from user/assistant turns (system reminders may mention them).
        assertTrue(
            history
                .filter { it.role == "user" || it.role == "assistant" }
                .none { it.content?.contains("[tools_used:") == true },
        )
    }

    @Test
    fun retriesOpenAppWhenLlmHallucinatesToolsUsedTag() = runBlocking {
        var opened: String? = null
        val registry = BuiltinTools.defaultRegistry(
            openApp = { pkg ->
                opened = pkg
                ToolResult.Ok("Открыто: $pkg")
            },
        )
        val llm = ScriptedLlm(
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        content = "Заметки открыты. [tools_used: open_app]",
                    ),
                ),
            ),
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        toolCalls = listOf(
                            ToolCall(
                                id = "o1",
                                function = ToolFunctionCall(
                                    name = BuiltinTools.OPEN_APP,
                                    arguments = """{"package":"com.miui.notes"}""",
                                ),
                            ),
                        ),
                    ),
                ),
            ),
            LlmResult.Success(
                LlmResponse(message = ChatMessage(role = "assistant", content = "Открыл Заметки.")),
            ),
        )
        val result = AgentOrchestrator(llm, registry).handleUserText("открой заметки")
        assertEquals("com.miui.notes", opened)
        assertTrue(result.toolsUsed.contains(BuiltinTools.OPEN_APP))
        assertFalse(result.assistantText!!.contains("[tools_used:"))
        assertEquals("Открыл Заметки.", result.assistantText)
    }

    @Test
    fun retriesCreateNoteWhenLlmHallucinatesNoteWritten() = runBlocking {
        var noteBody: String? = null
        val registry = BuiltinTools.defaultRegistry(
            createNote = { _, body ->
                noteBody = body
                ToolResult.Ok("Черновик заметки подготовлен")
            },
        )
        val llm = ScriptedLlm(
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        content = "В заметке теперь: «Привет всем». " +
                            "[tools_used: read_screen, ui_action, read_screen]",
                    ),
                ),
            ),
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        toolCalls = listOf(
                            ToolCall(
                                id = "n1",
                                function = ToolFunctionCall(
                                    name = BuiltinTools.CREATE_NOTE,
                                    arguments = """{"title":"Привет","body":"Привет всем"}""",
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
                        content = "Готовлю заметку.",
                    ),
                ),
            ),
        )
        val result = AgentOrchestrator(llm, registry)
            .handleUserText("запиши в заметки Привет всем")
        assertEquals("Привет всем", noteBody)
        assertTrue(result.toolsUsed.contains(BuiltinTools.CREATE_NOTE))
        assertFalse(result.assistantText!!.contains("[tools_used:"))
    }

    @Test
    fun supportsMoreThanFourReactSteps() = runBlocking {
        val clicks = AtomicInteger(0)
        val registry = BuiltinTools.defaultRegistry(
            openApp = { ToolResult.Ok("opened") },
            readScreen = { ToolResult.Ok("""[{"id":1,"text":"x"}]""") },
            uiAction = {
                clicks.incrementAndGet()
                ToolResult.Ok("click")
            },
        )
        fun tool(name: String, id: String, args: String = "{}") = LlmResult.Success(
            LlmResponse(
                message = ChatMessage(
                    role = "assistant",
                    toolCalls = listOf(
                        ToolCall(id = id, function = ToolFunctionCall(name = name, arguments = args)),
                    ),
                ),
            ),
        )
        val llm = ScriptedLlm(
            tool(BuiltinTools.OPEN_APP, "1", """{"package":"org.telegram.messenger"}"""),
            tool(BuiltinTools.READ_SCREEN, "2"),
            tool(BuiltinTools.UI_ACTION, "3", """{"action":"click","node":1}"""),
            tool(BuiltinTools.READ_SCREEN, "4"),
            tool(BuiltinTools.UI_ACTION, "5", """{"action":"click","node":2}"""),
            tool(BuiltinTools.READ_SCREEN, "6"),
            LlmResult.Success(
                LlmResponse(message = ChatMessage(role = "assistant", content = "Звонок в Telegram начат.")),
            ),
        )
        val result = AgentOrchestrator(llm, registry).handleUserText("позвони маме через telegram")
        assertEquals("Звонок в Telegram начат.", result.assistantText)
        assertEquals(2, clicks.get())
        assertTrue(result.toolsUsed.size >= 5)
        assertEquals(AgentOrchestrator.DEFAULT_MAX_REACT_STEPS, 100)
    }

    @Test
    fun propagatesCancellationExceptionInsteadOfSwallowing() = runBlocking {
        val llm = object : LlmProvider {
            override val id: String = "cancel"
            override suspend fun complete(request: LlmRequest): LlmResult {
                throw CancellationException("StandaloneCoroutine was cancelled")
            }
        }
        try {
            AgentOrchestrator(llm).handleUserText("тест")
            fail("expected CancellationException")
        } catch (e: CancellationException) {
            assertTrue(e.message!!.contains("cancelled"))
        }
    }

    @Test
    fun reactLoopSurvivesCancellationOfExternalUiScope() = runBlocking {
        var called: String? = null
        val registry = BuiltinTools.defaultRegistry(
            callContact = { name ->
                called = name
                ToolResult.Ok("Звоню: $name")
            },
        )
        val llm = object : LlmProvider {
            override val id: String = "slow"
            private var index = 0
            override suspend fun complete(request: LlmRequest): LlmResult {
                index += 1
                if (index == 1) {
                    delay(80)
                    return LlmResult.Success(
                        LlmResponse(
                            message = ChatMessage(
                                role = "assistant",
                                toolCalls = listOf(
                                    ToolCall(
                                        id = "1",
                                        function = ToolFunctionCall(
                                            name = BuiltinTools.CALL_CONTACT,
                                            arguments = """{"name_or_number":"мама"}""",
                                        ),
                                    ),
                                ),
                            ),
                        ),
                    )
                }
                return LlmResult.Success(
                    LlmResponse(message = ChatMessage(role = "assistant", content = "Звоню маме.")),
                )
            }
        }
        val orchestrator = AgentOrchestrator(llm, registry)
        supervisorScope {
            // Application-style job: not a child of the UI job we cancel.
            val agentJob = async {
                orchestrator.handleUserText("позвони маме")
            }
            val uiJob = async {
                delay(20)
            }
            uiJob.cancelAndJoin()
            val result = agentJob.await()
            assertEquals("мама", called)
            assertEquals("Звоню: мама", result.assistantText)
            assertTrue(result.voiceCallHandoff)
        }
    }

    @Test
    fun callTelegramIsSafeAndDoesNotNeedConfirmation() = runBlocking {
        var called: String? = null
        val registry = BuiltinTools.defaultRegistry(
            callTelegram = { name ->
                called = name
                ToolResult.Ok("Звоню в Telegram: $name.")
            },
        )
        val llm = ScriptedLlm(
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        toolCalls = listOf(
                            ToolCall(
                                id = "tg1",
                                function = ToolFunctionCall(
                                    name = BuiltinTools.CALL_TELEGRAM,
                                    arguments = """{"name_or_number":"жене"}""",
                                ),
                            ),
                        ),
                    ),
                ),
            ),
            LlmResult.Success(
                LlmResponse(message = ChatMessage(role = "assistant", content = "Звоню жене в Telegram.")),
            ),
        )
        val result = AgentOrchestrator(llm, registry)
            .handleUserText("позвони жене через телеграм")
        assertEquals("жене", called)
        assertFalse(result.awaitingConfirmation)
        assertTrue(result.toolsUsed.contains(BuiltinTools.CALL_TELEGRAM))
    }

    @Test
    fun retriesTelegramCallWhenModelSkipsCallTelegram() = runBlocking {
        var called: String? = null
        val registry = BuiltinTools.defaultRegistry(
            callTelegram = { name ->
                called = name
                ToolResult.Ok("Звоню в Telegram: $name.")
            },
        )
        val llm = ScriptedLlm(
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        content = "Готово: Сообщение отправлено",
                    ),
                ),
            ),
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        toolCalls = listOf(
                            ToolCall(
                                id = "tg2",
                                function = ToolFunctionCall(
                                    name = BuiltinTools.CALL_TELEGRAM,
                                    arguments = """{"name_or_number":"жене"}""",
                                ),
                            ),
                        ),
                    ),
                ),
            ),
            LlmResult.Success(
                LlmResponse(message = ChatMessage(role = "assistant", content = "Звоню жене в Telegram.")),
            ),
        )
        val history = mutableListOf<ChatMessage>()
        val result = AgentOrchestrator(llm, registry)
            .handleUserText("позвони жене через телеграм", history = history)
        assertEquals("жене", called)
        assertEquals("Звоню жене в Telegram.", result.assistantText)
        assertTrue(history.any { it.content == CallActionHeuristics.TELEGRAM_CALL_TOOL_REMINDER })
    }

    @Test
    fun incompleteTelegramSendDoesNotPrefixGotovo() = runBlocking {
        val registry = BuiltinTools.defaultRegistry(
            sendTelegram = { _, _ ->
                ToolResult.Ok(
                    "Открыт Telegram — продолжаю через экран. Не удалось отправить автоматически.",
                )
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
                                    arguments = """{"chat":"Жена","text":"привет"}""",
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
                        content =
                            "Открыт Telegram — продолжаю через экран. Не удалось отправить автоматически.",
                    ),
                ),
            ),
        )
        val orchestrator = AgentOrchestrator(llm, registry)
        val result = orchestrator.handleUserText("напиши жене в телеграм привет")
        assertFalse(result.awaitingConfirmation)
        assertFalse(result.assistantText!!.startsWith("Готово:"))
        assertTrue(result.assistantText!!.contains("продолжаю через экран"))
        assertFalse(result.assistantText!!.contains("Сообщение отправлено"))
        assertEquals(ru.vox.core.agent.AgentTurnOutcome.Failed, result.outcome)
        assertFalse(result.outcome.allowsRecipePersist)
    }

    @Test
    fun toolDescriptionsDistinguishTelegramCallAndMessage() {
        val registry = BuiltinTools.defaultRegistry()
        val send = registry.get(BuiltinTools.SEND_TELEGRAM_MESSAGE)!!
        val callTg = registry.get(BuiltinTools.CALL_TELEGRAM)!!
        val callPhone = registry.get(BuiltinTools.CALL_CONTACT)!!
        assertTrue(send.description.contains("ТОЛЬКО для отправки ТЕКСТОВЫХ"))
        assertTrue(send.description.contains("НИКОГДА не используй для звонков"))
        assertTrue(send.description.contains("без подтверждения") || send.sensitivity == ToolSensitivity.SAFE)
        assertEquals(ToolSensitivity.SAFE, send.sensitivity)
        assertEquals(ToolSensitivity.SENSITIVE, registry.get(BuiltinTools.FORGET_FACT)!!.sensitivity)
        assertTrue(callTg.description.contains("Голосовой звонок через Telegram"))
        assertTrue(callTg.description.contains("НИКОГДА не подменяй на send_telegram_message"))
        assertTrue(callPhone.description.contains("СОТОВОЙ СВЯЗИ"))
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("call_telegram"))
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("НИКОГДА send_telegram_message"))
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("Через что отправить"))
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("forget_fact"))
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("Контекст экрана"))
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("get_weather"))
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("get_current_time"))
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("navigate_back"))
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("неожиданном окне"))
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("ДОСТУП К ЭКРАНУ"))
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("НИКОГДА не отвечай «нет доступа к экрану"))
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("open_app"))
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("set_alarm"))
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("set_timer"))
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("UI_CONFIRMATION_REQUIRED"))
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("Новый будильник"))
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("НИКОГДА не говори «будильник поставлен»"))
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("click 27"))
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("поле row"))
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("Отключен насовсем"))
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("НИКОГДА не переключай"))
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("set_toggle"))
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("Отмени будильник"))
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("scroll_up"))
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("выполняй ТОЛЬКО последнее"))
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("НИКОГДА не доделывай"))
        assertTrue(AgentSystemPrompts.EN.contains("execute ONLY the latest"))
        assertTrue(AgentSystemPrompts.EN.contains("NEVER finish or repeat old action requests"))
        assertTrue(AgentSystemPrompts.EN.contains("set_alarm"))
        assertTrue(AgentSystemPrompts.EN.contains("set_toggle"))
        assertTrue(AgentSystemPrompts.EN.contains("UI_CONFIRMATION_REQUIRED"))
        assertTrue(AgentSystemPrompts.EN.contains("New alarm"))
        assertTrue(AgentSystemPrompts.EN.contains("NEVER say the alarm is set"))
        assertTrue(AgentSystemPrompts.EN.contains("click 27"))
        assertTrue(AgentSystemPrompts.EN.contains("row field"))
        assertTrue(AgentSystemPrompts.EN.contains("Disable permanently"))
        assertTrue(AgentSystemPrompts.EN.contains("NEVER toggle or confirm a row"))
        assertTrue(AgentSystemPrompts.EN.contains("scroll_up"))
        assertNotNull(registry.get(BuiltinTools.SET_ALARM))
        assertNotNull(registry.get(BuiltinTools.SET_TIMER))
        assertEquals(ToolSensitivity.SAFE, registry.get(BuiltinTools.SET_ALARM)!!.sensitivity)
        assertTrue(registry.get(BuiltinTools.UI_ACTION)!!.description.contains("navigate_back"))
        assertTrue(registry.get(BuiltinTools.UI_ACTION)!!.description.contains("scrollable"))
        assertTrue(registry.get(BuiltinTools.UI_ACTION)!!.description.contains("set_toggle"))
    }

    @Test
    fun fallbackFromToolsDoesNotExposeErrorNodeRequiredOrStepGlue() = runBlocking {
        var scrollArgs: String? = null
        val registry = BuiltinTools.defaultRegistry(
            openApp = { ToolResult.Ok("Открыто: Часы") },
            uiAction = { args ->
                scrollArgs = args
                if (args.contains("scroll") && !args.contains("\"node\"")) {
                    ToolResult.Err("node required")
                } else if (args.contains("click")) {
                    ToolResult.Ok("Нажимаю Включено")
                } else {
                    ToolResult.Ok("Прокручиваю экран")
                }
            },
        )
        val llm = ScriptedLlm(
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        toolCalls = listOf(
                            ToolCall(
                                id = "1",
                                function = ToolFunctionCall(
                                    name = BuiltinTools.OPEN_APP,
                                    arguments = """{"package":"com.android.deskclock"}""",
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
                        toolCalls = listOf(
                            ToolCall(
                                id = "2",
                                function = ToolFunctionCall(
                                    name = BuiltinTools.UI_ACTION,
                                    arguments = """{"action":"scroll"}""",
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
                        toolCalls = listOf(
                            ToolCall(
                                id = "3",
                                function = ToolFunctionCall(
                                    name = BuiltinTools.UI_ACTION,
                                    arguments = """{"action":"click","node":12}""",
                                ),
                            ),
                        ),
                    ),
                ),
            ),
            // Empty final content → fallbackFromTools
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(role = "assistant", content = "   "),
                ),
            ),
        )
        val result = AgentOrchestrator(llm, registry, maxReactSteps = 8)
            .handleUserText("Отмени будильник на 16:30")
        assertNotNull(scrollArgs)
        assertFalse(result.assistantText!!.contains("error: node required"))
        assertFalse(result.assistantText!!.contains("Прокручиваю экран"))
        assertFalse(result.assistantText!!.contains("Нажимаю Включено"))
        assertTrue(
            result.assistantText!!.contains("Часы") ||
                result.assistantText!!.contains("шаги") ||
                result.assistantText!!.contains("устройстве") ||
                result.assistantText == AgentUserCopy.done(AgentLocale.RU),
        )
    }

    @Test
    fun retriesThenFailsClosedOnPseudoClickNarrationForAlarm() = runBlocking {
        var alarmHour: Int? = null
        val registry = BuiltinTools.defaultRegistry(
            setAlarm = { hour, minute, _ ->
                alarmHour = hour
                ToolResult.Ok("Будильник на %02d:%02d запрошен".format(hour, minute))
            },
        )
        val llm = ScriptedLlm(
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        content = "Открыто: Часы\nclick 27\nclick 27\nclick 27.",
                    ),
                ),
            ),
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        toolCalls = listOf(
                            ToolCall(
                                id = "a1",
                                function = ToolFunctionCall(
                                    name = BuiltinTools.SET_ALARM,
                                    arguments = """{"hour":16,"minute":30}""",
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
                        content = "Поставил будильник на 16:30.",
                    ),
                ),
            ),
        )
        val history = mutableListOf<ChatMessage>()
        val result = AgentOrchestrator(llm, registry)
            .handleUserText("Поставь будильник на 16:30", history = history)
        assertEquals(16, alarmHour)
        assertEquals("Поставил будильник на 16:30.", result.assistantText)
        assertTrue(result.toolsUsed.contains(BuiltinTools.SET_ALARM))
        assertTrue(
            history.any {
                it.content == CallActionHeuristics.ALARM_TOOL_REMINDER ||
                    it.content?.startsWith(CallActionHeuristics.PSEUDO_TOOL_CALL_REMINDER) == true
            },
        )
    }

    @Test
    fun failsClosedWhenPseudoNarrationPersistsAfterRetry() = runBlocking {
        val llm = ScriptedLlm(
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        content = "Открыто: Часы\nclick 27\nclick 27.",
                    ),
                ),
            ),
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        content = "Открыто: Часы\nclick 27.",
                    ),
                ),
            ),
        )
        val history = mutableListOf<ChatMessage>()
        val result = AgentOrchestrator(
            llm = llm,
            registry = BuiltinTools.defaultRegistry(),
            maxReactSteps = 5,
        ).handleUserText("Поставь будильник на 16:30", history = history)
        assertEquals(AgentUserCopy.noToolCalled(AgentLocale.RU), result.error)
        assertTrue(result.toolsUsed.isEmpty())
        assertFalse(result.assistantText?.contains("click") == true)
    }

    @Test
    fun setAlarmToolParsesHourMinute() = runBlocking {
        var captured: Pair<Int, Int>? = null
        val registry = BuiltinTools.defaultRegistry(
            setAlarm = { hour, minute, message ->
                captured = hour to minute
                ToolResult.Ok("alarm:$hour:$minute:${message.orEmpty()}")
            },
        )
        val llm = ScriptedLlm(
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        toolCalls = listOf(
                            ToolCall(
                                id = "a1",
                                function = ToolFunctionCall(
                                    name = BuiltinTools.SET_ALARM,
                                    arguments = """{"hour":7,"minute":5,"message":"подъём"}""",
                                ),
                            ),
                        ),
                    ),
                ),
            ),
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(role = "assistant", content = "Будильник на 07:05."),
                ),
            ),
        )
        val result = AgentOrchestrator(llm, registry).handleUserText("будильник на 7:05")
        assertEquals(7 to 5, captured)
        assertTrue(result.toolsUsed.contains(BuiltinTools.SET_ALARM))
        assertEquals("Будильник на 07:05.", result.assistantText)
    }

    @Test
    fun retriesOnceOnFalseScreenAccessDenialWhenA11yAvailable() = runBlocking {
        var openHits = 0
        val registry = BuiltinTools.defaultRegistry(
            openApp = { pkg ->
                openHits += 1
                ToolResult.Ok("opened:$pkg")
            },
            readScreen = { ToolResult.Ok("""[{"id":1,"text":"14:37"}]""") },
        )
        val llm = ScriptedLlm(
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        content = "Не могу посмотреть оставшееся время — доступа к экрану таймера у меня нет.",
                    ),
                ),
            ),
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        toolCalls = listOf(
                            ToolCall(
                                id = "o1",
                                function = ToolFunctionCall(
                                    name = BuiltinTools.OPEN_APP,
                                    arguments = """{"package":"com.android.deskclock"}""",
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
                        content = "Осталось 14 минут 37 секунд.",
                    ),
                ),
            ),
        )
        val history = mutableListOf<ChatMessage>()
        val result = AgentOrchestrator(
            llm = llm,
            registry = registry,
            accessibilityAvailableProvider = { true },
        ).handleUserText("сколько осталось до конца таймера", history = history)
        assertEquals(1, openHits)
        assertEquals("Осталось 14 минут 37 секунд.", result.assistantText)
        assertTrue(result.toolsUsed.contains(BuiltinTools.OPEN_APP))
        assertTrue(history.any { it.content == CallActionHeuristics.SCREEN_ACCESS_TOOL_REMINDER })
    }

    @Test
    fun doesNotLoopWhenScreenAccessDenialPersistsAfterNudge() = runBlocking {
        val llm = ScriptedLlm(
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        content = "Нет доступа к экрану таймера.",
                    ),
                ),
            ),
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        content = "Всё ещё нет доступа к экрану.",
                    ),
                ),
            ),
        )
        val history = mutableListOf<ChatMessage>()
        val result = AgentOrchestrator(
            llm = llm,
            registry = BuiltinTools.defaultRegistry(),
            accessibilityAvailableProvider = { true },
            maxReactSteps = 5,
        ).handleUserText("сколько осталось на таймере", history = history)
        assertEquals("Всё ещё нет доступа к экрану.", result.assistantText)
        assertEquals(
            1,
            history.count { it.content == CallActionHeuristics.SCREEN_ACCESS_TOOL_REMINDER },
        )
        assertTrue(result.toolsUsed.isEmpty())
    }

    @Test
    fun skipsScreenAccessNudgeWhenAccessibilityUnavailable() = runBlocking {
        val llm = ScriptedLlm(
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        content = "Нет доступа к экрану.",
                    ),
                ),
            ),
        )
        val history = mutableListOf<ChatMessage>()
        val result = AgentOrchestrator(
            llm = llm,
            registry = BuiltinTools.defaultRegistry(),
            accessibilityAvailableProvider = { false },
        ).handleUserText("сколько осталось на таймере", history = history)
        assertEquals("Нет доступа к экрану.", result.assistantText)
        assertFalse(history.any { it.content == CallActionHeuristics.SCREEN_ACCESS_TOOL_REMINDER })
    }

    @Test
    fun retriesWeatherWhenModelClaimsToolMissing() = runBlocking {
        var city: String? = null
        val registry = BuiltinTools.defaultRegistry(
            getWeather = { c ->
                city = c
                ToolResult.Ok("В Москве ясно, +5.")
            },
        )
        val llm = ScriptedLlm(
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        content = "Погоду посмотреть не могу — такого инструмента у меня нет.",
                    ),
                ),
            ),
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        toolCalls = listOf(
                            ToolCall(
                                id = "w1",
                                function = ToolFunctionCall(
                                    name = BuiltinTools.GET_WEATHER,
                                    arguments = """{"city":"Москва"}""",
                                ),
                            ),
                        ),
                    ),
                ),
            ),
            LlmResult.Success(
                LlmResponse(message = ChatMessage(role = "assistant", content = "В Москве ясно, +5.")),
            ),
        )
        val history = mutableListOf(
            ChatMessage(role = "user", content = "какая погода"),
            ChatMessage(
                role = "assistant",
                content = "Инструмента погоды у меня нет",
            ),
        )
        val result = AgentOrchestrator(llm, registry).handleUserText("какая погода", history = history)
        assertEquals("Москва", city)
        assertTrue(result.toolsUsed.contains(BuiltinTools.GET_WEATHER))
        assertTrue(history.any { it.content == CallActionHeuristics.WEATHER_TOOL_REMINDER })
    }

    @Test
    fun timeFastPath_ignoresStaleHistoryClock() = runBlocking {
        var hits = 0
        val registry = BuiltinTools.defaultRegistry(
            getCurrentTime = {
                hits += 1
                ToolResult.Ok("Сейчас 12:31, пятница, 18 апреля 2026. Часовой пояс: Europe/Moscow.")
            },
        )
        val llm = ScriptedLlm(
            LlmResult.Success(
                LlmResponse(message = ChatMessage(role = "assistant", content = "should not run")),
            ),
        )
        val history = mutableListOf(
            ChatMessage(role = "user", content = "который час"),
            ChatMessage(role = "assistant", content = "Сейчас 11:38."),
        )
        val result = AgentOrchestrator(llm, registry).handleUserText("который час", history = history)
        assertEquals(1, hits)
        assertEquals(
            "Сейчас 12:31, пятница, 18 апреля 2026. Часовой пояс: Europe/Moscow.",
            result.assistantText,
        )
        assertTrue(result.toolsUsed.contains(BuiltinTools.GET_CURRENT_TIME))
        assertEquals(0, llm.completionCount)
    }

    @Test
    fun refreshesSystemPromptTimeOnEachLlmStep() = runBlocking {
        // ensureSystemPrompt + refresh per LLM step each call clock().
        val times = listOf(
            ZonedDateTime.of(2026, 4, 18, 11, 38, 0, 0, ZoneId.of("Europe/Moscow")),
            ZonedDateTime.of(2026, 4, 18, 12, 0, 0, 0, ZoneId.of("Europe/Moscow")),
            ZonedDateTime.of(2026, 4, 18, 12, 31, 0, 0, ZoneId.of("Europe/Moscow")),
        )
        var clockIdx = 0
        var step = 0
        val captured = mutableListOf<String>()
        val llm = object : LlmProvider {
            override val id: String = "capture-time"
            override suspend fun complete(request: LlmRequest): LlmResult {
                captured += request.messages.first { it.role == "system" }.content.orEmpty()
                return if (step++ == 0) {
                    LlmResult.Success(
                        LlmResponse(
                            message = ChatMessage(
                                role = "assistant",
                                toolCalls = listOf(
                                    ToolCall(
                                        id = "t1",
                                        function = ToolFunctionCall(
                                            name = BuiltinTools.OPEN_APP,
                                            arguments = """{"package":"com.android.settings"}""",
                                        ),
                                    ),
                                ),
                            ),
                        ),
                    )
                } else {
                    LlmResult.Success(
                        LlmResponse(message = ChatMessage(role = "assistant", content = "ок")),
                    )
                }
            }
        }
        AgentOrchestrator(
            llm = llm,
            registry = BuiltinTools.defaultRegistry(),
            clock = { times[clockIdx++.coerceAtMost(times.lastIndex)] },
        ).handleUserText("открой настройки")
        assertTrue(captured.size >= 2)
        assertTrue(captured[0].contains("12:00"))
        assertTrue(captured[1].contains("12:31"))
    }

    @Test
    fun fallbackFromTools_neverLeaksOpenUrlScreenJson() = runBlocking {
        val openPayload =
            """{"message":"Открыл https://yandex.ru/search/?text=курс+доллара в com.yandex.browser",""" +
                """"outcome":"sent","window_changed":false,"app_changed":false,"screen":[]}"""
        val registry = BuiltinTools.defaultRegistry(
            openUrl = { ToolResult.Ok(openPayload) },
            readScreen = { ToolResult.Ok("[]") },
        )
        val llm = ScriptedLlm(
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        toolCalls = listOf(
                            ToolCall(
                                id = "1",
                                function = ToolFunctionCall(
                                    name = BuiltinTools.OPEN_URL,
                                    arguments = """{"url":"https://yandex.ru"}""",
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
                        toolCalls = listOf(
                            ToolCall(
                                id = "2",
                                function = ToolFunctionCall(
                                    name = BuiltinTools.READ_SCREEN,
                                    arguments = "{}",
                                ),
                            ),
                        ),
                    ),
                ),
            ),
            // Empty final content → fallbackFromTools must humanize, not leak JSON.
            LlmResult.Success(
                LlmResponse(message = ChatMessage(role = "assistant", content = null)),
            ),
        )
        val result = AgentOrchestrator(llm, registry)
            .handleUserText("посмотри через браузер курс доллара")
        assertNotNull(result.assistantText)
        assertFalse(result.assistantText!!.contains("\"screen\""))
        assertFalse(result.assistantText!!.trim() == "[]")
        assertFalse(result.assistantText!!.contains("\"outcome\""))
        assertTrue(
            result.assistantText!!.contains("Открыл") ||
                result.assistantText!!.contains("Выполнил"),
        )
    }

    @Test
    fun clarifyInBatch_skipsLaterTools_andKeepsHistoryValid() = runBlocking {
        var opened = 0
        val registry = BuiltinTools.defaultRegistry(
            openApp = {
                opened += 1
                ToolResult.Ok("opened")
            },
            sendTelegram = { _, _ ->
                ToolResult.NeedsClarification("Кому написать?")
            },
        )
        val history = mutableListOf<ChatMessage>()
        val llm = ScriptedLlm(
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        content = null,
                        toolCalls = listOf(
                            ToolCall(
                                id = "tg",
                                function = ToolFunctionCall(
                                    BuiltinTools.SEND_TELEGRAM_MESSAGE,
                                    """{"chat":"","text":"hi"}""",
                                ),
                            ),
                            ToolCall(
                                id = "app",
                                function = ToolFunctionCall(
                                    BuiltinTools.OPEN_APP,
                                    """{"package":"org.telegram.messenger"}""",
                                ),
                            ),
                        ),
                    ),
                ),
            ),
        )
        val orch = AgentOrchestrator(llm, registry)
        val result = orch.handleUserText(
            "напиши привет",
            history = history,
        )
        assertTrue(result.awaitingClarification)
        assertTrue(orch.hasPendingClarification())
        assertEquals(0, opened)
        val toolMsgs = history.filter { it.role == "tool" }
        assertEquals(2, toolMsgs.size)
        assertEquals("tg", toolMsgs[0].toolCallId)
        assertEquals("app", toolMsgs[1].toolCallId)
        assertTrue(toolMsgs[1].content.orEmpty().startsWith("skipped:"))
        val cancelled = orch.handleUserText("отмена", history = mutableListOf())
        assertEquals(AgentTurnOutcome.Rejected, cancelled.outcome)
        assertFalse(orch.hasPendingClarification())
        assertEquals(0, opened)
    }

    @Test
    fun planChoiceModelMayOnlySupplyAnOfferedId() = runBlocking {
        val edits = mutableListOf<Pair<String, String?>>()
        var calls = 0
        val registry = BuiltinTools.defaultRegistry(
            editPlanTask = { target, title, _, _ ->
                if (target == "купить") {
                    ToolResult.NeedsClarification(
                        "Какую задачу?",
                        choiceIds = listOf("milk", "bread"),
                        choiceTitles = listOf("Купить молоко", "Купить хлеб"),
                    )
                } else {
                    edits += target to title
                    ToolResult.Ok("Обновил задачу")
                }
            },
            callContact = { calls++; ToolResult.Ok("Звоню") },
        )
        fun tool(name: String, args: String) = LlmResult.Success(
            LlmResponse(
                ChatMessage(
                    role = "assistant",
                    toolCalls = listOf(ToolCall("choice", function = ToolFunctionCall(name, args))),
                ),
            ),
        )
        val llm = ScriptedLlm(
            tool(BuiltinTools.EDIT_PLAN_TASK, """{"id_or_title":"купить","title":"Покупки"}"""),
            tool(BuiltinTools.EDIT_PLAN_TASK, """{"id_or_title":"outside","title":"Другое"}"""),
            tool(BuiltinTools.CALL_CONTACT, """{"name":"мама"}"""),
            tool(BuiltinTools.EDIT_PLAN_TASK, """{"id":"milk","id_or_title":"bread"}"""),
            tool(BuiltinTools.EDIT_PLAN_TASK, """{"id_or_title":"bread","title":"Подмена"}"""),
            LlmResult.Success(LlmResponse(ChatMessage(role = "assistant", content = "Готово"))),
        )
        val agent = AgentOrchestrator(llm, registry)
        assertTrue(agent.handleUserText("переименуй купить в Покупки").awaitingClarification)
        for (invalid in listOf("3", "первую или вторую", "подтверждаю", "-1")) {
            assertTrue(invalid, agent.handleUserText(invalid).awaitingClarification)
        }
        assertEquals(1, llm.completionCount)
        repeat(3) {
            assertTrue(agent.handleUserText("из пекарни").awaitingClarification)
            assertTrue(edits.isEmpty())
            assertEquals(0, calls)
        }
        assertEquals(AgentTurnOutcome.Completed, agent.handleUserText("из пекарни").outcome)
        assertEquals(listOf("bread" to "Покупки"), edits)
    }

    private class ScriptedLlm(
        private vararg val results: LlmResult,
    ) : LlmProvider {
        override val id: String = "scripted"
        private var index = 0
        val toolChoices = mutableListOf<String?>()
        val completionCount: Int get() = index

        override suspend fun complete(request: LlmRequest): LlmResult {
            toolChoices += request.toolChoice
            val result = results.getOrElse(index) { results.last() }
            index += 1
            return result
        }
    }

    @Test
    fun failsClosedOnZeroToolCancelAlarmCompletionClaim() = runBlocking {
        val claim =
            "Будильник на 17:30 отключён — в списке он теперь «Отключено»."
        val llm = ScriptedLlm(
            LlmResult.Success(
                LlmResponse(message = ChatMessage(role = "assistant", content = claim)),
            ),
            LlmResult.Success(
                LlmResponse(message = ChatMessage(role = "assistant", content = claim)),
            ),
        )
        val history = mutableListOf<ChatMessage>()
        val result = AgentOrchestrator(
            llm = llm,
            registry = BuiltinTools.defaultRegistry(),
            maxReactSteps = 5,
        ).handleUserText("Отмени будильник на 17:30", history = history)

        assertEquals(AgentUserCopy.noToolCalled(AgentLocale.RU), result.error)
        assertNull(result.assistantText)
        assertTrue(result.toolsUsed.isEmpty())
        assertFalse(history.any { it.role == "assistant" && it.content?.contains("отключён") == true })
        assertTrue(
            history.any {
                it.role == "system" &&
                    it.content == CallActionHeuristics.ALARM_TOGGLE_TOOL_REMINDER
            },
        )
        // First call auto; corrective retry must request tools.
        assertTrue(llm.toolChoices.size >= 2)
        assertEquals("auto", llm.toolChoices[0])
        assertEquals("required", llm.toolChoices[1])
    }

    @Test
    fun allowsPureQaWithoutDeviceActionGuard() = runBlocking {
        val llm = ScriptedLlm(
            LlmResult.Success(
                LlmResponse(message = ChatMessage(role = "assistant", content = "4")),
            ),
        )
        val result = AgentOrchestrator(
            llm = llm,
            registry = BuiltinTools.defaultRegistry(),
        ).handleUserText("Сколько будет 2+2?")
        assertEquals("4", result.assistantText)
        assertNull(result.error)
        assertEquals(listOf("auto"), llm.toolChoices)
    }

    @Test
    fun allowsClarifyingQuestionForIncompleteAlarmRequest() = runBlocking {
        val clarify = "Какое время будильника поставить?"
        val llm = ScriptedLlm(
            LlmResult.Success(
                LlmResponse(message = ChatMessage(role = "assistant", content = clarify)),
            ),
        )
        val result = AgentOrchestrator(
            llm = llm,
            registry = BuiltinTools.defaultRegistry(),
        ).handleUserText("Поставь будильник")
        assertEquals(clarify, result.assistantText)
        assertNull(result.error)
        assertEquals(listOf("auto"), llm.toolChoices)
    }
}
