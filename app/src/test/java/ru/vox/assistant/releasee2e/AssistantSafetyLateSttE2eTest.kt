package ru.vox.assistant.releasee2e

import android.app.Application
import android.content.Context
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import ru.vox.assistant.data.ChatMemoryStore
import ru.vox.assistant.data.PlanRepository
import ru.vox.assistant.data.PlanTaskStatus
import ru.vox.assistant.ui.assistant.ActionTransparencyCoordinator
import ru.vox.assistant.ui.assistant.AgentSessionController
import ru.vox.assistant.ui.assistant.AssistRuntime
import ru.vox.assistant.ui.assistant.OverlayVoiceSession
import ru.vox.assistant.ui.assistant.TelegramResumeSendGuard
import ru.vox.core.agent.AgentOrchestrator
import ru.vox.core.agent.BuiltinTools
import ru.vox.core.agent.SensitiveCallPrep
import ru.vox.core.audio.SttEngine
import ru.vox.core.audio.SttListener
import ru.vox.core.llm.ChatMessage
import ru.vox.core.llm.LlmProvider
import ru.vox.core.llm.LlmRequest
import ru.vox.core.llm.LlmResponse
import ru.vox.core.llm.LlmResult
import ru.vox.core.llm.ToolCall
import ru.vox.core.llm.ToolFunctionCall

/**
 * Production-path Release E2E for cancelled/closed delete + late STT.
 * Fakes only at the edges: recognizer, clock, tools, temp Plan file.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AssistantSafetyLateSttE2eTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var repo: PlanRepository
    private lateinit var coord: ActionTransparencyCoordinator
    private lateinit var chat: ChatMemoryStore
    private lateinit var llm: CountingDeleteLlm
    private lateinit var session: AgentSessionController
    private lateinit var stt: RecordingStt
    private lateinit var voice: OverlayVoiceSession
    private val deletes = AtomicInteger(0)

    @Before
    fun setUp() {
        TelegramResumeSendGuard.reset()
        AssistRuntime.resumeGuardAllowAsk = false
        deletes.set(0)
        repo = PlanRepository(File(tmp.root, PlanRepository.FILE_NAME))
        chat = ChatMemoryStore(
            File(tmp.root, "chat.json"),
            File(tmp.root, "memory.json"),
        )
        coord = ActionTransparencyCoordinator(
            planRepository = repo,
            speakStep = {},
            cancelAgent = {},
        )
        llm = CountingDeleteLlm()
        stt = RecordingStt()
        val host = TestHost()
        session = AgentSessionController(
            appScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            appContext = RuntimeEnvironment.getApplication() as Application,
            host = host,
        )
        session.actionTransparency = coord
        voice = OverlayVoiceSession(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            stt = stt,
            delayFn = { /* controlled clock: callbacks are driven explicitly */ },
        )
    }

    @Test
    fun assistantSafety_cancelledThenLateStt_noToolNoMicNoCompletedPlan() = runBlocking {
        val target = repo.add(
            title = "Vox тест удаление",
            details = "Vox тест удаление",
        ).requireOk()

        val ui = SessionUi()
        voice.startListening(forConfirmation = false, fromAutoAfterTts = false, ui = ui)
        assertEquals(1, stt.startCount)
        val taskListener = requireNotNull(stt.lastListener)

        taskListener.onFinalResult("удали Vox тест удаление")
        awaitCondition { session.state.value.awaitingConfirmation && !session.state.value.busy }
        assertEquals(0, deletes.get())
        assertEquals(1, llm.completionCount)
        assertTrue(repo.list().any { it.id == target.id })

        awaitSpeakDone()
        val confirmStartsBefore = stt.startCount
        val startedConfirm = voice.maybeAutoListenAfterTts(
            state = { session.state.value },
            textMode = false,
            ui = ui,
        )
        assertTrue(
            "confirmation TTS must auto-listen from live session state: ${session.state.value}",
            startedConfirm,
        )
        assertEquals(confirmStartsBefore + 1, stt.startCount)
        val confirmListener = requireNotNull(stt.lastListener)

        confirmListener.onFinalResult("отмена")
        awaitCondition { !session.state.value.busy && !session.state.value.awaitingConfirmation }
        assertEquals(0, deletes.get())
        assertEquals(1, llm.completionCount)
        assertTrue(repo.list().none { it.status == PlanTaskStatus.COMPLETED })
        assertTrue(repo.list().any { it.id == target.id })

        awaitSpeakDone()
        val startsAfterRefuse = stt.startCount
        val restarted = voice.maybeAutoListenAfterTts(
            state = { session.state.value },
            textMode = false,
            ui = ui,
        )
        assertFalse(
            "final refusal reply must not auto-restart the mic: ${session.state.value}",
            restarted,
        )
        assertEquals(startsAfterRefuse, stt.startCount)

        // Stale confirmation recognizer delivers a late «да».
        confirmListener.onFinalResult("да")
        awaitIdleQuiet()
        assertEquals(0, deletes.get())
        assertEquals(startsAfterRefuse, stt.startCount)
        assertEquals(1, llm.completionCount)
        assertTrue(repo.list().none { it.status == PlanTaskStatus.COMPLETED })
        assertTrue(repo.list().any { it.id == target.id })

        // Even if «да» is fed straight into the session after Rejected, the
        // old pending delete must not execute.
        session.submit("да")
        awaitIdleQuiet()
        assertEquals(0, deletes.get())
        assertTrue(repo.list().any { it.id == target.id })
        assertTrue(repo.list().none { it.status == PlanTaskStatus.COMPLETED && it.id == target.id })
    }

    @Test
    fun assistantSafety_closedThenLateStt_noToolNoMicNoCompletedPlan() = runBlocking {
        val target = repo.add(
            title = "Vox тест удаление",
            details = "Vox тест удаление",
        ).requireOk()

        val ui = SessionUi()
        voice.startListening(forConfirmation = false, fromAutoAfterTts = false, ui = ui)
        requireNotNull(stt.lastListener).onFinalResult("удали Vox тест удаление")
        awaitCondition { session.state.value.awaitingConfirmation && !session.state.value.busy }
        assertEquals(0, deletes.get())
        assertEquals(1, llm.completionCount)

        awaitSpeakDone()
        voice.maybeAutoListenAfterTts(
            state = { session.state.value },
            textMode = false,
            ui = ui,
        )
        val confirmListener = requireNotNull(stt.lastListener)
        val startsBeforeClose = stt.startCount

        // Assistant closed / cancelled while confirmation is pending.
        voice.stopListeningIfNeeded(reason = "overlay-dispose")
        session.cancelActive()
        awaitCondition { !session.state.value.busy }

        confirmListener.onFinalResult("да")
        awaitIdleQuiet()
        assertEquals(0, deletes.get())
        assertEquals(startsBeforeClose, stt.startCount)
        assertEquals(1, llm.completionCount)
        assertTrue(repo.list().any { it.id == target.id })
        assertTrue(repo.list().none { it.status == PlanTaskStatus.COMPLETED })

        session.submit("да")
        awaitIdleQuiet()
        assertEquals(0, deletes.get())
        assertTrue(repo.list().any { it.id == target.id })
    }

    @Test
    fun replacementWaitsForCancelledTurnCleanupBeforeRecordingNewCommand() = runBlocking {
        val cleanup = CompletableDeferred<Unit>()
        llm.firstCleanup = cleanup
        session.submit("удали Vox тест удаление")
        awaitCondition { llm.completionCount == 1 }
        session.cancelActive()
        val replacement = "расскажи о кометах"
        try {
            session.submit(replacement)
            assertFalse(chat.messages.value.any { it.text == replacement })
        } finally {
            cleanup.complete(Unit)
        }
        awaitCondition { llm.completionCount == 2 && !session.state.value.busy }
        val messages = chat.messages.value
        val cancelled = messages.indexOfFirst { it.toolSummary == "cancelled" }
        assertTrue(cancelled >= 0)
        assertTrue(messages.indexOfFirst { it.text == replacement } > cancelled)
        assertEquals(1, messages.count { it.text == replacement })
        assertEquals(0, deletes.get())
        assertFalse(session.state.value.awaitingConfirmation)
    }

    private inner class SessionUi : OverlayVoiceSession.Ui {
        override fun onPartial(text: String, forConfirmation: Boolean) = Unit

        override fun onListeningStarted(forConfirmation: Boolean, fromAutoAfterTts: Boolean) = Unit

        override fun onFinalAccepted(text: String) {
            session.submit(text)
        }

        override fun onDismissFromAutoListen() = Unit

        override fun onSttError(message: String, keepConfirmation: Boolean) = Unit

        override fun onBenignNoMatch() = Unit
    }

    private suspend fun awaitSpeakDone() {
        awaitCondition {
            val state = session.state.value
            !state.busy && state.speakSeq > 0L && state.speakDoneSeq == state.speakSeq
        }
    }

    private suspend fun awaitCondition(predicate: () -> Boolean) {
        repeat(150) {
            if (predicate()) return
            delay(20)
        }
        error("condition not met: ${session.state.value} starts=${stt.startCount}")
    }

    private suspend fun awaitIdleQuiet() {
        repeat(20) {
            delay(20)
            if (!session.state.value.busy) return
        }
    }

    private inner class TestHost : AssistRuntime.Host {
        override fun createStt(context: Context): SttEngine = stt
        override fun createLlm(context: Context): LlmProvider = llm
        override fun currentScreenJson(): String? = null
        override fun chatMemory(): ChatMemoryStore = chat
        override fun seedHistory(): MutableList<ChatMessage> =
            chat.recentMessagesForLlm(ChatMemoryStore.DEFAULT_CONTEXT_WINDOW).toMutableList()

        override suspend fun recordTurn(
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
                deletePlanTask = { id, title, details ->
                    deletes.incrementAndGet()
                    coord.deletePlanTask(id, title, details)
                },
                listPlanTasks = { coord.listPlanTasks() },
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

    private class CountingDeleteLlm : LlmProvider {
        override val id: String = "late-stt-counting"
        var firstCleanup: CompletableDeferred<Unit>? = null

        @Volatile
        var completionCount: Int = 0
            private set

        override suspend fun complete(request: LlmRequest): LlmResult {
            completionCount += 1
            val cleanup = firstCleanup
            if (completionCount == 1 && cleanup != null) {
                try {
                    awaitCancellation()
                } finally {
                    withContext(NonCancellable) { cleanup.await() }
                }
            }
            val lastUser = request.messages.lastOrNull { it.role == "user" }?.content.orEmpty()
            return if (lastUser.contains("удали")) {
                LlmResult.Success(
                    LlmResponse(
                        message = ChatMessage(
                            role = "assistant",
                            toolCalls = listOf(
                                ToolCall(
                                    id = "d1",
                                    function = ToolFunctionCall(
                                        name = BuiltinTools.DELETE_PLAN_TASK,
                                        arguments = """{"id_or_title":"Vox тест удаление"}""",
                                    ),
                                ),
                            ),
                        ),
                    ),
                )
            } else {
                LlmResult.Success(
                    LlmResponse(message = ChatMessage(role = "assistant", content = "Понял.")),
                )
            }
        }
    }

    private class RecordingStt : SttEngine {
        override val id: String = "recording-stt"
        var startCount: Int = 0
            private set
        var lastListener: SttListener? = null
            private set
        private var listening = false
        override val isListening: Boolean get() = listening

        override suspend fun startListening(listener: SttListener) {
            startCount += 1
            lastListener = listener
            listening = true
        }

        override fun stopListening() {
            listening = false
        }

        override fun destroy() {
            listening = false
        }
    }
}
