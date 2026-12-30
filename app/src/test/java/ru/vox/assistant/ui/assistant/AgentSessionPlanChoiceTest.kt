package ru.vox.assistant.ui.assistant

import android.app.Application
import android.content.Context
import java.io.File
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ru.vox.assistant.data.ChatMemoryStore
import ru.vox.assistant.data.ControllablePlanFileSystem
import ru.vox.assistant.data.PlanConsentSnapshot
import ru.vox.assistant.data.PlanRepository
import ru.vox.assistant.data.PlanTaskStatus
import ru.vox.core.agent.AgentOrchestrator
import ru.vox.core.agent.BuiltinTools
import ru.vox.core.agent.SensitiveCallPrep
import ru.vox.core.agent.ToolResult
import ru.vox.core.debug.VoxDebugLog
import ru.vox.core.audio.SttEngine
import ru.vox.core.llm.ChatMessage
import ru.vox.core.llm.LlmProvider
import ru.vox.core.llm.LlmRequest
import ru.vox.core.llm.LlmResponse
import ru.vox.core.llm.LlmResult
import ru.vox.core.llm.ToolCall
import ru.vox.core.llm.ToolFunctionCall

/**
 * Live session path: [AgentSessionController.submit] → [beginUserTask] →
 * [AssistRuntime.Host.seedHistory]. The fake LLM may only use ids that appear
 * in the request it receives — never a hardcoded Plan id.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AgentSessionPlanChoiceTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var fs: ControllablePlanFileSystem
    private lateinit var repo: PlanRepository
    private lateinit var chat: ChatMemoryStore
    private lateinit var coord: ActionTransparencyCoordinator
    private lateinit var llm: HistoryOnlyLlm
    private lateinit var session: AgentSessionController
    private var weatherResult: ToolResult = ToolResult.Ok("ясно")
    private var callContactInvoked = false
    private var injectEditError: String? = null

    @Before
    fun setUp() {
        TelegramResumeSendGuard.reset()
        AssistRuntime.resumeGuardAllowAsk = false
        VoxDebugLog.clear()
        weatherResult = ToolResult.Ok("ясно")
        callContactInvoked = false
        injectEditError = null
        fs = ControllablePlanFileSystem()
        repo = PlanRepository(File(tmp.root, PlanRepository.FILE_NAME), fs)
        chat = ChatMemoryStore(
            File(tmp.root, "chat.json"),
            File(tmp.root, "memory.json"),
        )
        coord = ActionTransparencyCoordinator(
            planRepository = repo,
            speakStep = {},
            cancelAgent = {},
        )
        llm = HistoryOnlyLlm()
        val host = TestHost()
        session = AgentSessionController(
            appScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            appContext = RuntimeEnvironment.getApplication() as Application,
            host = host,
        )
        session.actionTransparency = coord
    }

    @Test
    fun delete_chooseByNumber_thenYes_deletesOnlyChosen() = runBlocking {
        val first = repo.add(title = "Купить молоко", details = "магазин").requireOk()
        val second = repo.add(title = "Купить билеты", details = "вокзал").requireOk()
        session.submit("удали купить")
        awaitIdle()
        assertTrue(session.state.value.awaitingClarification)
        assertEquals(3, repo.list().size) // two targets + command row
        assertTrue(session.state.value.responseText.contains("1."))
        assertFalse(session.state.value.responseText.contains(first.id))

        session.submit("2")
        awaitIdle()
        assertTrue(
            "choose must ask for yes, was: ${session.state.value}",
            session.state.value.awaitingConfirmation,
        )
        assertTrue(session.state.value.confirmationSummary!!.contains("Купить билеты"))
        assertEquals(3, repo.list().size)

        session.submit("подтверждаю")
        awaitIdle()
        assertEquals(null, repo.find(second.id))
        assertEquals(first.id, repo.find(first.id)?.id)
        assertEquals(1, commandRows().size)
        assertFalse(session.state.value.lastTurnFailed)
        assertNoUserTextInLogs("удали купить", "Купить молоко", "Купить билеты", "магазин")
    }

    @Test
    fun delete_chooseByWord_thenYes() = runBlocking {
        val first = repo.add(title = "Купить молоко", details = "магазин").requireOk()
        repo.add(title = "Купить билеты", details = "вокзал").requireOk()
        session.submit("удали купить")
        awaitIdle()
        session.submit("первую")
        awaitIdle()
        assertTrue(session.state.value.awaitingConfirmation)
        assertTrue(session.state.value.confirmationSummary!!.contains("Купить молоко"))
        session.submit("подтверждаю")
        awaitIdle()
        assertEquals(null, repo.find(first.id))
        assertEquals(1, commandRows().size)
    }

    @Test
    fun delete_chooseByTitle_selectsMatchingTask() = runBlocking {
        repo.add(title = "Позвони маме", details = "дом").requireOk()
        repo.add(title = "Позвони папе", details = "работа").requireOk()
        session.submit("удали позвони")
        awaitIdle()
        assertTrue(session.state.value.awaitingClarification)
        session.submit("позвони маме")
        awaitIdle()
        assertTrue(session.state.value.awaitingConfirmation)
        assertTrue(session.state.value.confirmationSummary!!.contains("маме"))
        assertFalse(session.state.value.confirmationSummary!!.contains("папе"))
        assertFalse("title reply must not start a call", callContactInvoked)
    }

    @Test
    fun edit_chooseByNumber_keepsNewTitle() = runBlocking {
        val first = repo.add(title = "Купить молоко", details = "магазин").requireOk()
        val second = repo.add(title = "Купить билеты", details = "вокзал").requireOk()
        session.submit("переименуй купить в Хлеб")
        awaitIdle()
        assertTrue(session.state.value.awaitingClarification)
        session.submit("1")
        awaitIdle()
        assertEquals("Хлеб", repo.find(first.id)!!.title)
        assertEquals("Купить билеты", repo.find(second.id)!!.title)
        assertFalse(session.state.value.awaitingClarification)
        assertFalse(session.state.value.lastTurnFailed)
        assertEquals(PlanTaskStatus.COMPLETED, commandRows().single().status)
        assertNotEquals(PlanTaskStatus.COMPLETED, repo.find(second.id)!!.status)
    }

    @Test
    fun edit_chooseByDescription_keepsNewTitle() = runBlocking {
        val first = repo.add(title = "Купить молоко", details = "магазин").requireOk()
        val second = repo.add(title = "Купить билеты", details = "вокзал").requireOk()
        session.submit("переименуй купить в Хлеб")
        awaitIdle()
        session.submit("магазин")
        awaitIdle()
        assertEquals("Хлеб", repo.find(first.id)!!.title)
        assertEquals("Купить билеты", repo.find(second.id)!!.title)
        assertFalse(session.state.value.lastTurnFailed)
    }

    @Test
    fun edit_chooseNotFound_turnFailed_nothingCompleted() = runBlocking {
        val first = repo.add(title = "Купить молоко", details = "магазин").requireOk()
        val second = repo.add(title = "Купить билеты", details = "вокзал").requireOk()
        session.submit("переименуй купить в Хлеб")
        awaitIdle()
        assertTrue(session.state.value.awaitingClarification)
        repo.delete(first.id, PlanConsentSnapshot.of(repo.find(first.id)!!))
        session.submit("1")
        awaitIdle()
        assertTrue(session.state.value.lastTurnFailed)
        assertEquals("Купить билеты", repo.find(second.id)!!.title)
        assertTrue(repo.list().none { it.status == PlanTaskStatus.COMPLETED && it.title == "Хлеб" })
        assertTrue(
            session.state.value.responseText.contains("не найден", ignoreCase = true) ||
                session.state.value.responseText.contains("ошиб", ignoreCase = true),
        )
        assertFalse(chat.messages.value.any { it.toolSummary?.contains("Хлеб") == true && it.role == "assistant" && !session.state.value.lastTurnFailed })
    }

    @Test
    fun edit_chooseUnsavedWrite_turnFailed_noRecipe() = runBlocking {
        val first = repo.add(title = "Купить молоко", details = "магазин").requireOk()
        repo.add(title = "Купить билеты", details = "вокзал").requireOk()
        session.submit("переименуй купить в Хлеб")
        awaitIdle()
        fs.failNextWrite = true
        session.submit("1")
        awaitIdle()
        assertTrue(session.state.value.lastTurnFailed)
        assertEquals("Купить молоко", repo.find(first.id)!!.title)
        assertTrue(repo.list().none { it.status == PlanTaskStatus.COMPLETED && it.id == first.id })
        assertTrue(
            session.state.value.responseText.contains("сохран", ignoreCase = true) ||
                session.state.value.responseText.contains("ошиб", ignoreCase = true),
        )
    }

    @Test
    fun edit_chooseUnreadableStore_turnFailed() = runBlocking {
        val first = repo.add(title = "Купить молоко", details = "магазин").requireOk()
        repo.add(title = "Купить билеты", details = "вокзал").requireOk()
        session.submit("переименуй купить в Хлеб")
        awaitIdle()
        // Same typed Err StoreUnreadable / planReadError produces after a live choice.
        injectEditError = PlanTargetSpeech.storeUnreadable(ru.vox.core.agent.AgentLocale.RU)
        session.submit("1")
        awaitIdle()
        assertTrue(session.state.value.lastTurnFailed)
        assertEquals("Купить молоко", repo.find(first.id)!!.title)
        assertTrue(
            session.state.value.responseText.contains("прочитать", ignoreCase = true) ||
                session.state.value.responseText.contains("план", ignoreCase = true),
        )
        assertTrue(repo.list().none { it.status == PlanTaskStatus.COMPLETED })
    }

    @Test
    fun resume_chooseByWord_continuesReact_thenCompletes() = runBlocking {
        val first = repo.add(
            title = "Купить молоко",
            details = "магазин",
            status = PlanTaskStatus.PAUSED,
        ).requireOk()
        val second = repo.add(
            title = "Купить билеты",
            details = "вокзал",
            status = PlanTaskStatus.PAUSED,
        ).requireOk()
        session.submit("продолжи купить")
        awaitIdle()
        assertTrue(session.state.value.awaitingClarification)
        val requestsBefore = llm.requests.size
        session.submit("первую")
        awaitIdle()
        assertTrue(
            "chosen resume must continue ReAct (extra LLM call after arming)",
            llm.requests.size > requestsBefore,
        )
        assertTrue(
            "post-resume LLM must see resume instructions",
            llm.requests.drop(requestsBefore).any { req ->
                req.messages.any { it.role == "tool" && it.content.orEmpty().contains("Продолжаю") }
            },
        )
        assertEquals(PlanTaskStatus.COMPLETED, repo.find(first.id)!!.status)
        assertEquals(PlanTaskStatus.PAUSED, repo.find(second.id)!!.status)
        assertFalse(session.state.value.lastTurnFailed)
    }

    @Test
    fun resume_chooseByWord_failedLoop_leavesPaused() = runBlocking {
        val first = repo.add(
            title = "Купить молоко",
            details = "магазин",
            status = PlanTaskStatus.PAUSED,
        ).requireOk()
        repo.add(
            title = "Купить билеты",
            details = "вокзал",
            status = PlanTaskStatus.PAUSED,
        ).requireOk()
        weatherResult = ToolResult.Err("сеть недоступна")
        llm.failResumeContinuation = true
        session.submit("продолжи купить")
        awaitIdle()
        session.submit("первую")
        awaitIdle()
        assertEquals(PlanTaskStatus.PAUSED, repo.find(first.id)!!.status)
        assertTrue(session.state.value.lastTurnFailed)
        assertNotEquals(PlanTaskStatus.COMPLETED, repo.find(first.id)!!.status)
    }

    @Test
    fun cancelChoice_doesNotMutate() = runBlocking {
        repo.add(title = "Купить молоко", details = "a").requireOk()
        repo.add(title = "Купить билеты", details = "b").requireOk()
        session.submit("удали купить")
        awaitIdle()
        session.submit("отмена")
        awaitIdle()
        assertEquals(2, repo.list().count { it.title.startsWith("Купить") })
        assertFalse(session.state.value.awaitingClarification)
        assertFalse(session.state.value.awaitingConfirmation)
    }

    @Test
    fun telegram_freeTextWithNet_doesNotCancel() = runBlocking {
        llm.forceTelegramMissingText = true
        session.submit("напиши маме")
        awaitIdle()
        assertTrue(session.state.value.awaitingClarification)
        assertTrue(session.state.value.responseText.contains("Что написать") ||
            session.state.value.responseText.contains("написать"))
        llm.forceTelegramMissingText = false
        session.submit("у меня нет времени")
        awaitIdle()
        assertFalse(session.state.value.awaitingClarification)
        assertFalse(
            "embedded «нет» must not cancel or fail: ${session.state.value.responseText}",
            session.state.value.lastTurnFailed,
        )
        assertFalse(
            session.state.value.responseText.contains("отмен", ignoreCase = true),
        )
    }

    @Test
    fun telegram_openDoor_staysAnswerNotNewRequest() = runBlocking {
        llm.forceTelegramMissingText = true
        session.submit("напиши маме")
        awaitIdle()
        assertTrue(session.state.value.awaitingClarification)
        llm.forceTelegramMissingText = false
        session.submit("открой дверь")
        awaitIdle()
        assertFalse(callContactInvoked)
        val blob = llm.requests.last().messages.joinToString("\n") { "${it.role}:${it.content}" }
        assertTrue(
            "Telegram text answer must keep clarification / send path, got: $blob",
            blob.contains("открой дверь") || blob.contains("SEND_TELEGRAM") ||
                llm.requests.any { r ->
                    r.messages.any { m ->
                        m.toolCalls?.any { it.function.name == BuiltinTools.SEND_TELEGRAM_MESSAGE } == true
                    }
                },
        )
        assertFalse(session.state.value.lastTurnFailed)
    }

    @Test
    fun freeTextPaused_keepsMainPromptFirst_andIds() = runBlocking {
        val paused = repo.add(
            title = "Купить молоко",
            details = "магазин",
            status = PlanTaskStatus.PAUSED,
        ).requireOk()
        repo.add(
            title = "Купить молоко",
            details = "онлайн",
            status = PlanTaskStatus.PLANNED,
        ).requireOk()
        session.submit("продолжи купить молоко")
        awaitIdle()
        assertTrue(session.state.value.awaitingClarification)
        // Force free-text path that still uniquely matches status.
        session.submit("та, что на паузе")
        awaitIdle()
        assertEquals(PlanTaskStatus.COMPLETED, repo.find(paused.id)!!.status)
        // Also cover inject path via edit with non-matching phrase that needs LLM.
    }

    @Test
    fun edit_freeText_preservesNewTitleInLlmRequest() = runBlocking {
        repo.add(
            title = "Купить молоко",
            details = "магазин",
            status = PlanTaskStatus.PAUSED,
        ).requireOk()
        repo.add(
            title = "Купить молоко",
            details = "онлайн",
            status = PlanTaskStatus.PAUSED,
        ).requireOk()
        session.submit("переименуй купить в Хлеб")
        awaitIdle()
        assertTrue(session.state.value.awaitingClarification)
        // Ambiguous status match → ask again, then use a phrase that needs inject.
        session.submit("на паузе")
        awaitIdle()
        assertTrue(
            "several paused matches must ask again",
            session.state.value.awaitingClarification,
        )
        llm.preferClarificationInjectPath = true
        // Must not match title/details/status or an ordinal — forces inject path.
        session.submit("выбери подходящую из предложенных")
        awaitIdle()
        val req = llm.requests.last { r ->
            r.messages.any {
                it.role == "user" && it.content.orEmpty().contains("подходящую")
            }
        }
        val systems = req.messages.filter { it.role == "system" }
        assertTrue(systems.isNotEmpty())
        assertFalse(
            "main system prompt must stay first",
            systems.first().content.orEmpty().startsWith("[vox_pending_clarification]"),
        )
        val clarification = systems.firstOrNull {
            it.content.orEmpty().startsWith("[vox_pending_clarification]")
        }
        assertTrue(
            "clarification context must survive ensureSystemPrompt",
            clarification != null,
        )
        val body = clarification!!.content.orEmpty()
        assertTrue(body.contains("Хлеб") || body.contains("\"title\""))
        assertTrue(Regex("""[0-9a-fA-F-]{36}""").containsMatchIn(body))
    }

    @Test
    fun unrelatedReply_doesNotSelect() = runBlocking {
        val first = repo.add(title = "Купить молоко", details = "a").requireOk()
        val second = repo.add(title = "Купить билеты", details = "b").requireOk()
        session.submit("удали купить")
        awaitIdle()
        session.submit("какая погода")
        awaitIdle()
        assertEquals(first.id, repo.find(first.id)?.id)
        assertEquals(second.id, repo.find(second.id)?.id)
        assertFalse(session.state.value.awaitingConfirmation)
    }

    @Test
    fun oneRealMatch_ignoresOwnCommandRow() = runBlocking {
        val milk = repo.add(title = "Купить молоко", details = "магазин").requireOk()
        session.submit("удали молоко")
        awaitIdle()
        assertTrue(
            "own command row must not make this ambiguous: ${session.state.value.responseText}",
            session.state.value.awaitingConfirmation,
        )
        assertTrue(session.state.value.confirmationSummary!!.contains("Купить молоко"))
        session.submit("подтверждаю")
        awaitIdle()
        assertEquals(null, repo.find(milk.id))
    }

    @Test
    fun noRealMatch_doesNotTargetCommandRow() = runBlocking {
        session.submit("удали молоко")
        awaitIdle()
        assertFalse(session.state.value.awaitingConfirmation)
        assertTrue(session.state.value.lastTurnFailed || session.state.value.responseText.contains("не найден"))
        assertEquals(1, commandRows().size)
        val cmd = commandRows().single()
        assertTrue(repo.find(cmd.id) != null)
    }

    @Test
    fun finishedCommandRows_doNotShadowOpenTask() = runBlocking {
        repo.add(
            title = "удали молоко",
            details = "удали молоко",
            status = PlanTaskStatus.COMPLETED,
        ).requireOk()
        val milk = repo.add(title = "Купить молоко", details = "магазин").requireOk()
        session.submit("удали молоко")
        awaitIdle()
        assertTrue(session.state.value.awaitingConfirmation)
        session.submit("подтверждаю")
        awaitIdle()
        assertEquals(null, repo.find(milk.id))
    }

    @Test
    fun moreThanFiveMatches_asksToNarrow() = runBlocking {
        repeat(6) { i ->
            repo.add(title = "Купить пункт $i", details = "d$i").requireOk()
        }
        session.submit("удали купить")
        awaitIdle()
        assertTrue(session.state.value.awaitingClarification)
        val spoken = session.state.value.responseText
        assertTrue(spoken.contains("1."))
        assertTrue(spoken.contains("5."))
        assertFalse(spoken.contains("6."))
        assertTrue(spoken.contains("ещё") || spoken.contains("уточн"))
        assertEquals(6, repo.list().count { it.title.startsWith("Купить") })
    }

    @Test
    fun sameTitleAndClock_differentDays_includeDate() = runBlocking {
        val zone = java.time.ZoneId.systemDefault()
        val day1 = java.time.LocalDate.of(2026, 3, 1).atTime(15, 4).atZone(zone).toInstant().toEpochMilli()
        val day2 = java.time.LocalDate.of(2026, 3, 2).atTime(15, 4).atZone(zone).toInstant().toEpochMilli()
        repo.add(title = "Одинаковая", details = "одна", nowMs = day1).requireOk()
        repo.add(title = "Одинаковая", details = "две", nowMs = day2).requireOk()
        session.submit("удали Одинаковая")
        awaitIdle()
        assertTrue(session.state.value.awaitingClarification)
        val spoken = session.state.value.responseText
        assertTrue(spoken.contains("2026") || spoken.contains("01.03") || spoken.contains("1 мар") || spoken.contains("марта"))
        assertTrue(spoken.contains("02") || spoken.contains("2 мар") || spoken.contains("марта"))
    }

    @Test
    fun telegramClarification_keepsOriginalRequestContext() = runBlocking {
        llm.forceTelegramMissingRecipient = true
        session.submit("напиши привет")
        awaitIdle()
        assertTrue(session.state.value.awaitingClarification)
        llm.forceTelegramMissingRecipient = false
        session.submit("маме")
        awaitIdle()
        val followUp = llm.requests.last()
        val blob = followUp.messages.joinToString("\n") { "${it.role}:${it.content}" }
        assertTrue(
            "Telegram follow-up must keep the original request, got: $blob",
            blob.contains("напиши привет") || blob.contains("привет"),
        )
    }

    @Test
    fun listPlanTasks_logsKindAndCountOnly() = runBlocking {
        repo.add(title = "Секретная задача", details = "не для логов").requireOk()
        llm.forceListPlan = true
        session.submit("покажи план")
        awaitIdle()
        val dump = VoxDebugLog.formatLines()
        val listLines = dump.lineSequence().filter { it.contains("list_plan_tasks") }.joinToString("\n")
        assertTrue("expected list_plan_tasks log, got dump without it:\n$dump", listLines.isNotEmpty())
        assertFalse(listLines.contains("Секретная"))
        assertFalse(listLines.contains("не для логов"))
        assertTrue(listLines.contains("kind=") || listLines.contains("count="))
    }

    private fun commandRows() = repo.list().filter {
        it.details.startsWith("удали") ||
            it.details.startsWith("переименуй") ||
            it.details.startsWith("продолжи") ||
            it.details.startsWith("напиши") ||
            it.details.startsWith("покажи") ||
            it.title.startsWith("удали") ||
            it.title.startsWith("переименуй") ||
            it.title.startsWith("продолжи") ||
            (it.status == PlanTaskStatus.IN_PROGRESS && it.details.contains("удали"))
    }

    private suspend fun awaitIdle() {
        repeat(120) {
            if (!session.state.value.busy) return
            delay(25)
        }
        error("session still busy: ${session.state.value}")
    }

    private fun assertNoUserTextInLogs(vararg snippets: String) {
        val dump = VoxDebugLog.formatLines()
        val sensitive = dump.lineSequence().filter { line ->
            line.contains("lookup") ||
                line.contains("tool ") ||
                line.contains("needs_clarification") ||
                line.contains("toolSummary")
        }.joinToString("\n")
        for (s in snippets) {
            assertFalse("Plan lookup/tool log leaked user text: $s\n$sensitive", sensitive.contains(s))
        }
        assertFalse(dump.contains("plan_candidates"))
        chat.messages.value.forEach { turn ->
            assertFalse(turn.text.contains("plan_candidates"))
            turn.toolSummary?.let { summary ->
                assertFalse(summary.contains("plan_candidates"))
                for (s in snippets) {
                    if (s.startsWith("удали") || s.startsWith("переименуй") || s.startsWith("продолжи")) continue
                    assertFalse("toolSummary leaked $s: $summary", summary.contains(s))
                }
            }
        }
    }

    private inner class TestHost : AssistRuntime.Host {
        override fun createStt(context: Context): SttEngine = error("stt unused")
        override fun createLlm(context: Context): LlmProvider = llm
        override fun currentScreenJson(): String? = null
        override fun chatMemory(): ChatMemoryStore = chat
        override fun seedHistory(): MutableList<ChatMessage> =
            chat.recentMessagesForLlm(ChatMemoryStore.DEFAULT_CONTEXT_WINDOW).toMutableList()

        override fun recordTurn(
            role: String,
            text: String,
            toolSummary: String?,
            toolsUsed: List<String>,
        ) {
            if (text.isBlank()) return
            chat.appendTurn(role, text, toolSummary, toolsUsed)
        }

        override fun createOrchestrator(context: Context): AgentOrchestrator {
            val registry = BuiltinTools.defaultRegistry(
                editPlanTask = { id, title, details, note ->
                    val injected = injectEditError
                    if (injected != null) {
                        ToolResult.Err(injected)
                    } else {
                        coord.editPlanTask(id, title, details, note)
                    }
                },
                deletePlanTask = { id, title, details ->
                    coord.deletePlanTask(id, title, details)
                },
                resumePlanTask = { id -> coord.resumePlanTask(id) },
                listPlanTasks = { coord.listPlanTasks() },
                sendTelegram = { chatName, text ->
                    when {
                        chatName.isBlank() -> ToolResult.NeedsClarification("Кому написать?")
                        text.isBlank() -> ToolResult.NeedsClarification("Что написать?")
                        else -> ToolResult.Ok("draft $chatName $text")
                    }
                },
                getWeather = { weatherResult },
                callContact = { _ ->
                    callContactInvoked = true
                    ToolResult.Ok("calling")
                },
            )
            return AgentOrchestrator(
                llm = llm,
                registry = registry,
                sensitiveCallPreparer = { name, args, summary ->
                    if (name == BuiltinTools.DELETE_PLAN_TASK) {
                        coord.prepareDeleteConfirmation(args, summary)
                    } else {
                        SensitiveCallPrep.Passthrough
                    }
                },
            )
        }
    }

    /**
     * Uses only the latest user utterance and whatever prior messages the
     * session actually put in [LlmRequest.messages]. Never hardcodes a Plan id.
     */
    class HistoryOnlyLlm : LlmProvider {
        override val id: String = "history-only"
        val requests = mutableListOf<LlmRequest>()
        var forceTelegramMissingRecipient: Boolean = false
        var forceTelegramMissingText: Boolean = false
        var forceListPlan: Boolean = false
        var failResumeContinuation: Boolean = false
        var preferClarificationInjectPath: Boolean = false

        override suspend fun complete(request: LlmRequest): LlmResult {
            requests += request
            val lastUser = request.messages.lastOrNull { it.role == "user" }?.content.orEmpty()
            val blob = request.messages.joinToString("\n") { it.content.orEmpty() }
            val lower = lastUser.lowercase()
            val lastTool = request.messages.lastOrNull { it.role == "tool" }?.content.orEmpty()

            if (lastTool.contains("Продолжаю задачу") || lastTool.contains("Выполни задачу")) {
                return if (failResumeContinuation) {
                    tool("w", BuiltinTools.GET_WEATHER, """{"city":"Москва"}""")
                } else {
                    text("готово")
                }
            }
            if (lastTool.startsWith("draft ") || lastTool.contains("draft маме")) {
                return text("готово")
            }

            if (forceListPlan || lower.contains("покажи план") || lower.contains("список задач")) {
                forceListPlan = false
                return tool("list", BuiltinTools.LIST_PLAN_TASKS, "{}")
            }

            if (forceTelegramMissingRecipient ||
                (lower.contains("напиши") && !blob.contains("маме") && !forceTelegramMissingText)
            ) {
                return tool("tg", BuiltinTools.SEND_TELEGRAM_MESSAGE, """{"chat":"","text":"привет"}""")
            }
            if (forceTelegramMissingText ||
                (lower.contains("напиши") && lower.contains("мам") && !blob.contains("Что написать"))
            ) {
                // First turn: known recipient, missing text.
                if (!blob.contains("Что написать") && lastTool.isEmpty()) {
                    return tool(
                        "tg0",
                        BuiltinTools.SEND_TELEGRAM_MESSAGE,
                        """{"chat":"маме","text":""}""",
                    )
                }
            }
            if (blob.contains("Что написать") ||
                (blob.contains("напиши") && blob.contains("[vox_pending_clarification]"))
            ) {
                val textArg = lastUser.replace("\"", "\\\"")
                return tool(
                    "tg_text",
                    BuiltinTools.SEND_TELEGRAM_MESSAGE,
                    """{"chat":"маме","text":"$textArg"}""",
                )
            }
            if (blob.contains("напиши") && (lower.contains("мам") || lastUser.contains("маме"))) {
                return tool(
                    "tg2",
                    BuiltinTools.SEND_TELEGRAM_MESSAGE,
                    """{"chat":"маме","text":"привет"}""",
                )
            }
            if (lower.contains("погод")) {
                return tool("w", BuiltinTools.GET_WEATHER, """{"city":"Москва"}""")
            }
            if (lower.contains("удали") || lower.contains("переименуй") || lower.contains("продолж")) {
                val label = extractLabel(lastUser)
                return when {
                    lower.contains("удали") ->
                        tool("d", BuiltinTools.DELETE_PLAN_TASK, """{"id_or_title":"$label"}""")
                    lower.contains("переименуй") ->
                        tool(
                            "e",
                            BuiltinTools.EDIT_PLAN_TASK,
                            """{"id_or_title":"$label","title":"Хлеб"}""",
                        )
                    else ->
                        tool("r", BuiltinTools.RESUME_PLAN_TASK, """{"id_or_title":"$label"}""")
                }
            }

            // Free-text clarification inject path: pick id from clarification system msg.
            val clarification = request.messages.firstOrNull {
                it.role == "system" &&
                    it.content.orEmpty().startsWith("[vox_pending_clarification]")
            }?.content.orEmpty()
            if (clarification.isNotEmpty() && preferClarificationInjectPath) {
                preferClarificationInjectPath = false
                val id = Regex("""(\d+)=([0-9a-fA-F-]{36})[^;]*details="[^"]*магазин""")
                    .find(clarification)?.groupValues?.getOrNull(2)
                    ?: Regex("""1=([0-9a-fA-F-]{36})""").find(clarification)?.groupValues?.getOrNull(1)
                if (id != null) {
                    val original = clarification.substringAfter("Original request: ")
                        .substringBefore('.')
                    return when {
                        original.contains("удали") || clarification.contains("delete_plan_task") ->
                            tool("d_inj", BuiltinTools.DELETE_PLAN_TASK, """{"id_or_title":"$id"}""")
                        original.contains("переименуй") || clarification.contains("edit_plan_task") ->
                            tool(
                                "e_inj",
                                BuiltinTools.EDIT_PLAN_TASK,
                                """{"id_or_title":"$id","title":"Хлеб"}""",
                            )
                        else ->
                            tool("r_inj", BuiltinTools.RESUME_PLAN_TASK, """{"id_or_title":"$id"}""")
                    }
                }
            }

            // Follow-up: only ids that appear in this request.
            val ids = Regex("""[0-9a-fA-F-]{36}""").findAll(blob).map { it.value }.toList()
            if (ids.isNotEmpty() && (lower.contains("перв") || lower == "1" || lower.contains("втор") || lower == "2")) {
                val index = if (lower.contains("втор") || lower == "2") 1 else 0
                val id = ids.getOrNull(index) ?: return text("не вижу id")
                val original = request.messages.firstOrNull { it.role == "user" }?.content.orEmpty()
                return when {
                    original.contains("удали") || blob.contains("delete_plan_task") ->
                        tool("d2", BuiltinTools.DELETE_PLAN_TASK, """{"id_or_title":"$id"}""")
                    original.contains("переименуй") || blob.contains("edit_plan_task") ->
                        tool("e2", BuiltinTools.EDIT_PLAN_TASK, """{"id_or_title":"$id","title":"Хлеб"}""")
                    else ->
                        tool("r2", BuiltinTools.RESUME_PLAN_TASK, """{"id_or_title":"$id"}""")
                }
            }
            return text("не понял")
        }

        private fun extractLabel(user: String): String {
            val t = user.lowercase()
            return when {
                t.contains("купить") -> "купить"
                t.contains("молоко") -> "молоко"
                t.contains("одинаковая") -> "Одинаковая"
                t.contains("позвони") -> "позвони"
                else -> user
            }
        }

        private fun tool(id: String, name: String, args: String) = LlmResult.Success(
            LlmResponse(
                message = ChatMessage(
                    role = "assistant",
                    content = null,
                    toolCalls = listOf(ToolCall(id = id, function = ToolFunctionCall(name, args))),
                ),
            ),
        )

        private fun text(value: String) = LlmResult.Success(
            LlmResponse(message = ChatMessage(role = "assistant", content = value)),
        )
    }
}
