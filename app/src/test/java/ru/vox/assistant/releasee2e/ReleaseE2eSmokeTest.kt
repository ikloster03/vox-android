package ru.vox.assistant.releasee2e

import android.speech.SpeechRecognizer
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ru.vox.assistant.data.PlanRepository
import ru.vox.assistant.data.PlanTaskStatus
import ru.vox.assistant.ui.assistant.ActionTransparencyCoordinator
import ru.vox.assistant.ui.assistant.PostTtsAutoListenPolicy
import ru.vox.assistant.ui.assistant.SttListenGate
import ru.vox.assistant.ui.assistant.TelegramResumeSendGuard
import ru.vox.assistant.ui.assistant.TelegramUiSendDecision
import ru.vox.assistant.ui.assistant.VoiceCallHandoffSessionPolicy
import ru.vox.core.agent.ActionStepSpeechFormatter
import ru.vox.core.agent.AgentOrchestrator
import ru.vox.core.agent.AgentTurnOutcome
import ru.vox.core.agent.AssistantMetaTags
import ru.vox.core.agent.BuiltinTools
import ru.vox.core.agent.CallActionHeuristics
import ru.vox.core.agent.ToolResult
import ru.vox.core.agent.ToolSensitivity
import ru.vox.core.audio.RecognitionServiceSelector
import ru.vox.core.audio.SttRetryPolicy
import ru.vox.core.llm.ChatMessage
import ru.vox.core.llm.LlmProvider
import ru.vox.core.llm.LlmRequest
import ru.vox.core.llm.LlmResponse
import ru.vox.core.llm.LlmResult
import ru.vox.core.llm.ToolCall
import ru.vox.core.llm.ToolFunctionCall
import ru.vox.feature.a11y.AccessibilityWindowPicker
import ru.vox.feature.a11y.AppNavigationRecovery
import ru.vox.feature.a11y.ScreenDistiller
import ru.vox.feature.a11y.ScreenFailureContext
import ru.vox.feature.a11y.SemanticClickHelper
import ru.vox.assistant.ui.navigation.AppVersionLabel
import ru.vox.assistant.ui.navigation.AssistantMenu
import ru.vox.assistant.ui.navigation.AssistantMenuAction
import ru.vox.assistant.ui.navigation.VoxBottomBarStyle
import ru.vox.assistant.ui.navigation.VoxBottomTabs
import ru.vox.assistant.ui.navigation.VoxNavigation
import ru.vox.feature.a11y.TelegramAdapter
import ru.vox.feature.a11y.TelegramChatContext
import ru.vox.feature.a11y.TelegramRecipientGate
import ru.vox.feature.a11y.TelegramSendClickPolicy

/**
 * Anti-flap **Release E2E** smoke suite — deterministic, no network, no emulators,
 * no [Thread.sleep] races. Gate for `.github/workflows/release.yml`.
 *
 * Run: `./gradlew releaseE2eSmokeTest`
 */
class ReleaseE2eSmokeTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val zone: ZoneId = ZoneId.of("Europe/Moscow")
    private val tgPkg = TelegramAdapter.TELEGRAM_PACKAGE

    @Before
    fun resetTelegramGuards() {
        TelegramResumeSendGuard.reset()
    }

    // -------------------------------------------------------------------------
    // 1. Voice loop + auto-STT after TTS / quiet NO_MATCH
    // -------------------------------------------------------------------------

    @Test
    fun voiceLoop_noAutoListenAfterFinalReply_confirmOnly_andQuietNoMatch() = runBlocking {
        val llm = ScriptedLlm(
            LlmResult.Success(
                LlmResponse(message = ChatMessage(role = "assistant", content = "Привет!")),
            ),
        )
        val result = AgentOrchestrator(llm, BuiltinTools.defaultRegistry()).handleUserText("привет")
        assertEquals("Привет!", result.assistantText)
        assertFalse(result.awaitingConfirmation)

        // Final reply TTS must NOT auto-start STT (ambient speech ≠ new task).
        assertFalse(
            PostTtsAutoListenPolicy.shouldAutoListen(
                textMode = false,
                busy = false,
                speakDoneSeq = 3L,
                expectedSpeakSeq = 3L,
                awaitingConfirmation = false,
            ),
        )
        // Confirmation prompt may auto-listen once.
        assertTrue(
            PostTtsAutoListenPolicy.shouldAutoListen(
                textMode = false,
                busy = false,
                speakDoneSeq = 3L,
                expectedSpeakSeq = 3L,
                awaitingConfirmation = true,
            ),
        )
        assertFalse(
            PostTtsAutoListenPolicy.shouldAutoListen(
                textMode = false,
                busy = true,
                speakDoneSeq = 3L,
                expectedSpeakSeq = 3L,
                awaitingConfirmation = true,
            ),
        )
        assertTrue(PostTtsAutoListenPolicy.POST_TTS_PAUSE_MS in 250L..350L)
        assertTrue(
            PostTtsAutoListenPolicy.isBenignNoSpeechError(
                "STT ERROR_NO_MATCH (7): речь не распознана",
            ),
        )
        // Benign NO_MATCH must not look like a hard failure that re-loops with error UI.
        assertFalse(
            PostTtsAutoListenPolicy.isBenignNoSpeechError(
                "STT ERROR_CLIENT (5): клиентская ошибка",
            ),
        )

        // Listen gate: stop after phrase / dismiss drops late results.
        val gate = SttListenGate()
        val token = gate.begin(reason = "listen")
        gate.invalidate(reason = "phrase-accepted")
        assertFalse(gate.shouldAccept(token))
    }

    // -------------------------------------------------------------------------
    // 2. Explicit Telegram send (no confirmation) + honest incomplete result
    // -------------------------------------------------------------------------

    @Test
    fun telegramSend_explicitChannel_runsWithoutConfirmation_honestResult() = runBlocking {
        val sent = AtomicReference<Pair<String, String>?>(null)
        val registry = BuiltinTools.defaultRegistry(
            sendTelegram = { chat, text ->
                sent.set(chat to text)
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
                            toolCall(
                                "tg1",
                                BuiltinTools.SEND_TELEGRAM_MESSAGE,
                                """{"chat":"Мама","text":"Я дома"}""",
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
        val orch = AgentOrchestrator(llm, registry)
        val result = orch.handleUserText("отправь маме в телеграм что я дома")
        assertFalse(result.awaitingConfirmation)
        assertEquals("Мама" to "Я дома", sent.get())
        assertFalse(result.assistantText!!.contains("Сообщение отправлено"))
        assertFalse(result.assistantText!!.startsWith("Готово:"))
        assertTrue(result.assistantText!!.contains("продолжаю через экран"))
        assertEquals(AgentTurnOutcome.Failed, result.outcome)
        assertFalse(VoiceCallHandoffSessionPolicy.effectsFor(result).markCompleted)
    }

    @Test
    fun forgetFact_requiresConfirmation() = runBlocking {
        val forgotten = AtomicReference<String?>(null)
        val registry = BuiltinTools.defaultRegistry(
            forgetFact = { query ->
                forgotten.set(query)
                ToolResult.Ok("ok")
            },
        )
        val llm = ScriptedLlm(
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        toolCalls = listOf(
                            toolCall(
                                "f1",
                                BuiltinTools.FORGET_FACT,
                                """{"query":"жена"}""",
                            ),
                        ),
                    ),
                ),
            ),
        )
        val orch = AgentOrchestrator(llm, registry)
        val pending = orch.handleUserText("забудь факт про жену")
        assertTrue(pending.awaitingConfirmation)
        assertEquals(AgentTurnOutcome.NeedsInput, pending.outcome)
        assertEquals(null, forgotten.get())
        val confirmed = orch.handleUserText("подтверждаю")
        assertEquals("жена", forgotten.get())
        assertFalse(confirmed.awaitingConfirmation)
        assertEquals(AgentTurnOutcome.Completed, confirmed.outcome)
    }

    @Test
    fun turnOutcomes_success_reject_failure_exhausted_local() = runBlocking {
        // Local informational answer
        val timeHits = AtomicInteger(0)
        val registry = BuiltinTools.defaultRegistry(
            getCurrentTime = {
                timeHits.incrementAndGet()
                ToolResult.Ok("Сейчас 12:00.")
            },
            forgetFact = { ToolResult.Err("storage down") },
            openApp = { ToolResult.Ok("opened:$it") },
            readScreen = { ToolResult.Ok("""[{"id":1}]""") },
            uiAction = { ToolResult.Ok("clicked") },
        )
        val local = AgentOrchestrator(
            ScriptedLlm(
                LlmResult.Success(
                    LlmResponse(message = ChatMessage(role = "assistant", content = "no")),
                ),
            ),
            registry,
        ).handleUserText("который час")
        assertEquals(AgentTurnOutcome.Completed, local.outcome)
        assertTrue(VoiceCallHandoffSessionPolicy.effectsFor(local).markCompleted)

        // Chat with zero tools
        val chat = AgentOrchestrator(
            ScriptedLlm(
                LlmResult.Success(
                    LlmResponse(message = ChatMessage(role = "assistant", content = "Привет!")),
                ),
            ),
            BuiltinTools.defaultRegistry(),
        ).handleUserText("привет")
        assertEquals(AgentTurnOutcome.Completed, chat.outcome)

        // Rejection
        val denyLlm = ScriptedLlm(
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        toolCalls = listOf(
                            toolCall("f1", BuiltinTools.FORGET_FACT, """{"query":"x"}"""),
                        ),
                    ),
                ),
            ),
        )
        val denyOrch = AgentOrchestrator(denyLlm, registry)
        assertEquals(AgentTurnOutcome.NeedsInput, denyOrch.handleUserText("забудь факт x").outcome)
        val denied = denyOrch.handleUserText("отмена")
        assertEquals(AgentTurnOutcome.Rejected, denied.outcome)
        assertFalse(VoiceCallHandoffSessionPolicy.effectsFor(denied).markCompleted)

        // Confirmed tool failure
        val failLlm = ScriptedLlm(
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        toolCalls = listOf(
                            toolCall("f2", BuiltinTools.FORGET_FACT, """{"query":"x"}"""),
                        ),
                    ),
                ),
            ),
        )
        val failOrch = AgentOrchestrator(failLlm, registry)
        failOrch.handleUserText("забудь факт x")
        val failed = failOrch.handleUserText("подтверждаю")
        assertEquals(AgentTurnOutcome.Failed, failed.outcome)
        assertFalse(VoiceCallHandoffSessionPolicy.effectsFor(failed).markCompleted)

        // Exhausted budget
        val exhaustLlm = ScriptedLlm(
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        toolCalls = listOf(
                            toolCall("1", BuiltinTools.OPEN_APP, """{"package":"x"}"""),
                        ),
                    ),
                ),
            ),
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        toolCalls = listOf(
                            toolCall("2", BuiltinTools.READ_SCREEN, "{}"),
                        ),
                    ),
                ),
            ),
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        toolCalls = listOf(
                            toolCall("3", BuiltinTools.UI_ACTION, """{"action":"click","node":1}"""),
                        ),
                    ),
                ),
            ),
        )
        val exhausted = AgentOrchestrator(
            exhaustLlm,
            registry,
            maxReactSteps = 3,
            stepBudgetChunk = 3,
        ).handleUserText("длинная задача")
        assertEquals(AgentTurnOutcome.Exhausted, exhausted.outcome)
        assertFalse(VoiceCallHandoffSessionPolicy.effectsFor(exhausted).markCompleted)
    }

    // -------------------------------------------------------------------------
    // 3. Safe tools without confirmation
    // -------------------------------------------------------------------------

    @Test
    fun safeTools_callContact_createNote_getWeather_getCurrentTime() = runBlocking {
        val called = AtomicReference<String?>(null)
        val note = AtomicReference<Pair<String?, String>?>(null)
        val weatherCity = AtomicReference<String?>(null)
        val timeHits = AtomicInteger(0)

        val registry = BuiltinTools.defaultRegistry(
            callContact = { name ->
                called.set(name)
                ToolResult.Ok("Звоню: $name")
            },
            createNote = { title, body ->
                note.set(title to body)
                ToolResult.Ok("Черновик заметки «${title ?: "Заметка"}»: $body")
            },
            getWeather = { city ->
                weatherCity.set(city)
                ToolResult.Ok("Погода в ${city ?: "Москве"}: ясно, +5°C (мок).")
            },
            getCurrentTime = {
                timeHits.incrementAndGet()
                ToolResult.Ok("2026-12-18 12:00 (Europe/Moscow)")
            },
        )

        // call_contact — successful Ok terminates ReAct with tool text (0 extra LLM calls)
        var llm = ScriptedLlm(
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        toolCalls = listOf(
                            toolCall("c1", BuiltinTools.CALL_CONTACT, """{"name_or_number":"мама"}"""),
                        ),
                    ),
                ),
            ),
            LlmResult.Success(
                LlmResponse(message = ChatMessage(role = "assistant", content = "Звоню маме.")),
            ),
        )
        var r = AgentOrchestrator(llm, registry).handleUserText("позвони маме")
        assertEquals("мама", called.get())
        assertFalse(r.awaitingConfirmation)
        assertEquals("Звоню: мама", r.assistantText)
        assertTrue(r.voiceCallHandoff)
        assertEquals(1, llm.completionCount)

        // create_note
        llm = ScriptedLlm(
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        toolCalls = listOf(
                            toolCall(
                                "n1",
                                BuiltinTools.CREATE_NOTE,
                                """{"title":"Список","body":"молоко"}""",
                            ),
                        ),
                    ),
                ),
            ),
            LlmResult.Success(
                LlmResponse(message = ChatMessage(role = "assistant", content = "Записал в заметки.")),
            ),
        )
        r = AgentOrchestrator(llm, registry).handleUserText("запиши молоко")
        assertEquals("Список" to "молоко", note.get())
        assertFalse(r.awaitingConfirmation)

        // get_weather (mocked — no network)
        llm = ScriptedLlm(
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        toolCalls = listOf(
                            toolCall("w1", BuiltinTools.GET_WEATHER, """{"city":"Москва"}"""),
                        ),
                    ),
                ),
            ),
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        content = "В Москве ясно, плюс пять.",
                    ),
                ),
            ),
        )
        r = AgentOrchestrator(llm, registry).handleUserText("погода в Москве")
        assertEquals("Москва", weatherCity.get())
        assertFalse(r.awaitingConfirmation)
        assertTrue(r.assistantText!!.contains("ясно"))

        // get_current_time — local fast-path, no LLM
        llm = ScriptedLlm(
            LlmResult.Success(
                LlmResponse(message = ChatMessage(role = "assistant", content = "should not run")),
            ),
        )
        r = AgentOrchestrator(llm, registry).handleUserText("который час")
        assertEquals(1, timeHits.get())
        assertEquals(0, llm.completionCount)
        assertTrue(r.toolsUsed.contains(BuiltinTools.GET_CURRENT_TIME))
        assertFalse(r.awaitingConfirmation)
        assertTrue(r.assistantText!!.contains("2026-12-18") || r.assistantText!!.contains("12:00"))
    }

    // -------------------------------------------------------------------------
    // 4. Anti-hallucination ([tools_used: …])
    // -------------------------------------------------------------------------

    @Test
    fun antiHallucination_stripsTags_andCorrectiveRetry() = runBlocking {
        val called = AtomicBoolean(false)
        val registry = BuiltinTools.defaultRegistry(
            callContact = { _ ->
                called.set(true)
                ToolResult.Ok("Звоню: мама")
            },
        )
        val llm = ScriptedLlm(
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        content = "Звоню маме.\n[tools_used: call_contact]",
                    ),
                ),
            ),
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        toolCalls = listOf(
                            toolCall("c1", BuiltinTools.CALL_CONTACT, """{"name_or_number":"мама"}"""),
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
        assertTrue(called.get())
        assertTrue(result.toolsUsed.contains(BuiltinTools.CALL_CONTACT))
        assertTrue(result.voiceCallHandoff)
        assertEquals("Звоню: мама", result.assistantText)
        assertFalse(result.assistantText!!.contains("[tools_used:"))
        assertEquals(
            "Звоню маме.",
            AssistantMetaTags.strip("Звоню маме.\n[tools_used: call_contact]"),
        )
        assertTrue(
            history
                .filter { it.role == "user" || it.role == "assistant" }
                .none { it.content?.contains("[tools_used:") == true },
        )
    }

    // -------------------------------------------------------------------------
    // 5. STT resilience (ranking + rotation + hard-reset retry)
    // -------------------------------------------------------------------------

    @Test
    fun sttResilience_googleOverAiAi_rotateNoMatch_hardResetBusy() {
        val own = "ru.vox.assistant"
        val ranked = RecognitionServiceSelector.rank(
            ownPackage = own,
            candidates = listOf(
                RecognitionServiceSelector.ServiceCandidate(own, "ru.vox.feature.voice.VoxRecognitionService"),
                RecognitionServiceSelector.ServiceCandidate("com.google.android.as", "As"),
                RecognitionServiceSelector.ServiceCandidate("com.google.android.tts", "Tts"),
                RecognitionServiceSelector.ServiceCandidate(
                    "com.google.android.googlequicksearchbox",
                    "Search",
                ),
            ),
        )
        assertEquals(
            listOf(
                "com.google.android.tts",
                "com.google.android.googlequicksearchbox",
                "com.google.android.as",
            ),
            ranked.map { it.packageName },
        )
        assertTrue(SttRetryPolicy.shouldRotateService(SpeechRecognizer.ERROR_NO_MATCH, 2))
        assertFalse(SttRetryPolicy.shouldRotateService(SpeechRecognizer.ERROR_NO_MATCH, 0))
        assertTrue(SttRetryPolicy.isRecoverableStartError(SpeechRecognizer.ERROR_RECOGNIZER_BUSY))
        assertTrue(SttRetryPolicy.isRecoverableStartError(SpeechRecognizer.ERROR_SERVER_DISCONNECTED))
        assertTrue(SttRetryPolicy.shouldRetry(SpeechRecognizer.ERROR_RECOGNIZER_BUSY, retryCount = 0))
        assertTrue(SttRetryPolicy.shouldRetry(SpeechRecognizer.ERROR_SERVER_DISCONNECTED, retryCount = 1))
        assertFalse(SttRetryPolicy.shouldRetry(SpeechRecognizer.ERROR_RECOGNIZER_BUSY, retryCount = 2))
        assertEquals(300L, SttRetryPolicy.delayMsForRetryAttempt(0))
        assertEquals(600L, SttRetryPolicy.delayMsForRetryAttempt(1))
    }

    // -------------------------------------------------------------------------
    // 5b. Weather/time hallucination retry + TTS barge-in policy
    // -------------------------------------------------------------------------

    @Test
    fun weatherAndTime_hallucinationRetry_andFreshClockPrompt() = runBlocking {
        val weatherCity = AtomicReference<String?>(null)
        val timeHits = AtomicInteger(0)
        val registry = BuiltinTools.defaultRegistry(
            getWeather = { city ->
                weatherCity.set(city)
                ToolResult.Ok("В Москве ясно.")
            },
            getCurrentTime = {
                timeHits.incrementAndGet()
                ToolResult.Ok("Сейчас 12:31.")
            },
        )

        var llm = ScriptedLlm(
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        content = "Инструмента погоды у меня нет",
                    ),
                ),
            ),
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        toolCalls = listOf(
                            toolCall("w1", BuiltinTools.GET_WEATHER, """{"city":"Москва"}"""),
                        ),
                    ),
                ),
            ),
            LlmResult.Success(
                LlmResponse(message = ChatMessage(role = "assistant", content = "В Москве ясно.")),
            ),
        )
        var history = mutableListOf(
            ChatMessage(role = "assistant", content = "Инструмента погоды у меня нет"),
        )
        var r = AgentOrchestrator(llm, registry).handleUserText("какая погода", history = history)
        assertEquals("Москва", weatherCity.get())
        assertTrue(r.toolsUsed.contains(BuiltinTools.GET_WEATHER))
        assertTrue(history.any { it.content == CallActionHeuristics.WEATHER_TOOL_REMINDER })

        llm = ScriptedLlm(
            LlmResult.Success(
                LlmResponse(message = ChatMessage(role = "assistant", content = "should not run")),
            ),
        )
        history = mutableListOf(ChatMessage(role = "assistant", content = "Сейчас 11:38."))
        r = AgentOrchestrator(llm, registry).handleUserText("который час", history = history)
        assertEquals(1, timeHits.get())
        assertEquals(0, llm.completionCount)
        assertTrue(r.toolsUsed.contains(BuiltinTools.GET_CURRENT_TIME))
        assertEquals("Сейчас 12:31.", r.assistantText)
    }

    @Test
    fun ttsBargeInPolicy_andWindowPickerUnderOverlay() {
        assertTrue(PostTtsAutoListenPolicy.TTS_DONE_FALLBACK_MIN_MS >= 15_000L)
        assertEquals(
            PostTtsAutoListenPolicy.TTS_DONE_FALLBACK_MIN_MS,
            PostTtsAutoListenPolicy.fallbackTimeoutMs(10),
        )
        assertFalse(
            PostTtsAutoListenPolicy.shouldAutoListen(
                textMode = false,
                busy = false,
                speakDoneSeq = 3L,
                expectedSpeakSeq = 3L,
                interruptedSpeakSeq = 3L,
                awaitingConfirmation = true,
            ),
        )
        assertTrue(
            PostTtsAutoListenPolicy.shouldAutoListen(
                textMode = false,
                busy = false,
                speakDoneSeq = 4L,
                expectedSpeakSeq = 4L,
                interruptedSpeakSeq = 3L,
                awaitingConfirmation = true,
            ),
        )
        assertFalse(
            PostTtsAutoListenPolicy.shouldAutoListen(
                textMode = false,
                busy = false,
                speakDoneSeq = 4L,
                expectedSpeakSeq = 4L,
                interruptedSpeakSeq = 3L,
                awaitingConfirmation = false,
            ),
        )
        assertTrue(PostTtsAutoListenPolicy.POST_BARGE_IN_PAUSE_MS in 100L..200L)

        val picked = AccessibilityWindowPicker.pickBest(
            listOf(
                AccessibilityWindowPicker.Candidate(
                    id = 1,
                    type = AccessibilityWindowPicker.TYPE_APPLICATION,
                    layer = 20,
                    packageName = "ru.vox.assistant",
                ),
                AccessibilityWindowPicker.Candidate(
                    id = 2,
                    type = AccessibilityWindowPicker.TYPE_APPLICATION,
                    layer = 10,
                    packageName = "com.miui.weather2",
                    hasContent = true,
                ),
            ),
        )
        assertEquals("com.miui.weather2", picked?.packageName)
    }

    // -------------------------------------------------------------------------
    // 6. ui_action click reliability (parent walk + gesture bounds)
    // -------------------------------------------------------------------------

    @Test
    fun uiActionClick_parentWalkAndGestureFallbackContract() {
        assertTrue(SemanticClickHelper.shouldContinueParentWalk(0, "android.view.ViewGroup"))
        assertFalse(
            SemanticClickHelper.shouldContinueParentWalk(
                1,
                "androidx.recyclerview.widget.RecyclerView",
            ),
        )
        assertFalse(SemanticClickHelper.shouldContinueParentWalk(6, "android.view.ViewGroup"))
        assertTrue(SemanticClickHelper.isValidTapBounds(10, 20, 110, 80))
        assertFalse(SemanticClickHelper.isValidTapBounds(0, 0, 0, 0))
        assertEquals(60f, SemanticClickHelper.tapCenterX(20, 100), 0.01f)
        assertEquals(50f, SemanticClickHelper.tapCenterY(20, 80), 0.01f)
        assertTrue(SemanticClickHelper.TAP_DURATION_MS in 40L..80L)

        // End-to-end tool path: ui_action click is SAFE and executes immediately.
        runBlocking {
            val clicks = AtomicInteger(0)
            val registry = BuiltinTools.defaultRegistry(
                uiAction = { args ->
                    clicks.incrementAndGet()
                    ToolResult.Ok("clicked:$args")
                },
            )
            val llm = ScriptedLlm(
                LlmResult.Success(
                    LlmResponse(
                        message = ChatMessage(
                            role = "assistant",
                            toolCalls = listOf(
                                toolCall(
                                    "u1",
                                    BuiltinTools.UI_ACTION,
                                    """{"action":"click","node":3}""",
                                ),
                            ),
                        ),
                    ),
                ),
                LlmResult.Success(
                    LlmResponse(message = ChatMessage(role = "assistant", content = "Нажал.")),
                ),
            )
            val result = AgentOrchestrator(llm, registry).handleUserText("нажми кнопку")
            assertEquals(1, clicks.get())
            assertFalse(result.awaitingConfirmation)
            assertEquals("Нажал.", result.assistantText)
        }
    }

    @Test
    fun navigationRecovery_budgetAndPromptContract() {
        assertEquals(1, AppNavigationRecovery.MAX_CLEAN_RELAUNCH)
        assertTrue(AppNavigationRecovery.MAX_BACK_STEPS in 2..3)
        assertTrue(AppNavigationRecovery.BACK_SETTLE_MS in 350L..450L)
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("navigate_back"))
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("выполняй ТОЛЬКО последнее"))
        assertTrue(
            BuiltinTools.defaultRegistry().get(BuiltinTools.UI_ACTION)!!
                .description.contains("navigate_back"),
        )
        val context = ScreenFailureContext.format(
            reason = "Неожиданное окно",
            packageName = "org.telegram.messenger.web",
            nodes = listOf(
                ScreenDistiller.DistilledNode(1, text = "Отмена", clickable = true),
            ),
            recoverySteps = listOf("back: exhausted_after_3 [fail]", "relaunch: ok"),
        )
        assertTrue(context.contains("pkg=org.telegram.messenger.web"))
        assertTrue(context.contains("recovery=["))
        assertFalse(context.contains(TelegramAdapter.FORBIDDEN_FAKE_SUCCESS))
    }

    // -------------------------------------------------------------------------
    // App UI: Assistant + Settings bottom nav + Settings hub
    // -------------------------------------------------------------------------

    @Test
    fun appNavigation_fourRootTabs_andSettingsHubWithBackVisibility() {
        assertEquals(
            listOf(
                VoxNavigation.CHAT,
                VoxNavigation.TASKS,
                VoxNavigation.NOTES,
                VoxNavigation.SETTINGS,
            ),
            VoxNavigation.rootTabs,
        )
        assertEquals(4, VoxBottomTabs.size)
        assertEquals(VoxNavigation.TASKS, VoxBottomTabs[1].route)
        assertEquals(VoxNavigation.NOTES, VoxBottomTabs[2].route)
        assertEquals(
            listOf(
                AssistantMenuAction.CLEAR_CHAT,
                AssistantMenuAction.MEMORY,
                AssistantMenuAction.PLAN,
            ),
            AssistantMenu.actions,
        )
        assertEquals("Vox v0.1.0 (1)", AppVersionLabel.display("0.1.0", 1))
        assertEquals(
            listOf(
                VoxNavigation.PERMISSIONS,
                VoxNavigation.SYSTEM_APIS,
                VoxNavigation.APP_FUNCTIONS,
                VoxNavigation.MCP_SERVERS,
                VoxNavigation.DEFAULT_APPS,
                VoxNavigation.APP_EXPLORER,
                VoxNavigation.SELF_CHECK,
                VoxNavigation.LANGUAGE,
                VoxNavigation.MODELS,
                VoxNavigation.LLM,
                VoxNavigation.ON_DEVICE_LLM,
                VoxNavigation.TEST,
            ),
            VoxNavigation.settingsHubDestinations,
        )
        assertTrue(VoxNavigation.showsBottomBar(VoxNavigation.CHAT))
        assertTrue(VoxNavigation.showsBottomBar(VoxNavigation.SETTINGS))
        assertFalse(VoxNavigation.showsBottomBar(VoxNavigation.PLAN))
        assertFalse(VoxNavigation.showsBottomBar(VoxNavigation.MEMORY))
        VoxNavigation.settingsHubDestinations.forEach { nested ->
            assertFalse(
                "Bottom pill must hide on nested Settings route: $nested",
                VoxNavigation.showsBottomBar(nested),
            )
            assertTrue(VoxNavigation.isNestedSettingsRoute(nested))
            assertNotNull(VoxNavigation.titleResFor(nested))
        }
        listOf(
            VoxNavigation.PLAN,
            VoxNavigation.MEMORY,
            VoxNavigation.PLAN_COMPLETED,
            VoxNavigation.planTaskRoute(VoxNavigation.NEW_ITEM_ID),
            VoxNavigation.memoryFactRoute("fact-1"),
        ).forEach { nested ->
            assertFalse(
                "Bottom pill must hide on nested Plan/Memory route: $nested",
                VoxNavigation.showsBottomBar(nested),
            )
            assertTrue(VoxNavigation.isNestedPlanMemoryRoute(nested))
            assertNotNull(VoxNavigation.titleResFor(nested))
        }
    }

    @Test
    fun planTools_sensitivityAndSpeechFormatting() {
        val registry = BuiltinTools.defaultRegistry()
        assertEquals(ToolSensitivity.SENSITIVE, registry.get(BuiltinTools.DELETE_PLAN_TASK)!!.sensitivity)
        assertEquals(ToolSensitivity.SAFE, registry.get(BuiltinTools.LIST_PLAN_TASKS)!!.sensitivity)
        assertEquals(ToolSensitivity.SAFE, registry.get(BuiltinTools.PAUSE_CURRENT_TASK)!!.sensitivity)
        val spoken = ActionStepSpeechFormatter.forSpeech(
            "Шаг pkg=org.telegram.messenger id=12 bounds=[1,2,3,4]",
        )
        assertFalse(spoken.contains("pkg="))
        assertFalse(spoken.contains("id="))
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("resume_plan_task"))
    }

    @Test
    fun appNavigation_bottomBarChromeAndImeHideContract() {
        assertTrue(VoxBottomBarStyle.HEIGHT_DP in 58..62)
        assertEquals(16, VoxBottomBarStyle.HORIZONTAL_PADDING_DP)
        assertTrue(VoxBottomBarStyle.ICON_SIZE_DP in 22..24)
        assertTrue(VoxBottomBarStyle.LABEL_SP in 11..12)
        assertTrue(VoxBottomBarStyle.MIN_TOUCH_TARGET_DP >= 48)
        assertTrue(VoxBottomBarStyle.ABOVE_PILL_GAP_DP in 10..12)
        assertEquals(
            VoxBottomBarStyle.HEIGHT_DP +
                VoxBottomBarStyle.OUTER_BOTTOM_PADDING_DP +
                VoxBottomBarStyle.ABOVE_PILL_GAP_DP,
            VoxBottomBarStyle.CONTENT_GAP_DP,
        )
        assertTrue(
            VoxBottomBarStyle.shouldShowFloatingBar(VoxNavigation.CHAT, imeVisible = false),
        )
        assertTrue(
            VoxBottomBarStyle.shouldShowFloatingBar(VoxNavigation.SETTINGS, imeVisible = false),
        )
        assertFalse(
            "Floating pill must hide while IME is visible on Chat",
            VoxBottomBarStyle.shouldShowFloatingBar(VoxNavigation.CHAT, imeVisible = true),
        )
        assertFalse(
            "Plan is nested — pill stays hidden",
            VoxBottomBarStyle.shouldShowFloatingBar(VoxNavigation.PLAN, imeVisible = false),
        )
        assertFalse(
            VoxBottomBarStyle.shouldShowFloatingBar(VoxNavigation.MEMORY, imeVisible = false),
        )
        assertFalse(
            VoxBottomBarStyle.shouldShowFloatingBar(VoxNavigation.PERMISSIONS, imeVisible = false),
        )
    }

    // -------------------------------------------------------------------------
    // 7. Assistant safety invariants (roadmap 09/24)
    // Controlled clocks, fake tools, recorded node trees; no Thread.sleep.
    // -------------------------------------------------------------------------

    @Test
    fun assistantSafety_cancelledThenLateStt_noToolNoMicNoCompletedPlan() = runBlocking {
        val deletes = AtomicInteger(0)
        val planFile = File(tmp.root, PlanRepository.FILE_NAME)
        val repo = PlanRepository(planFile)
        val coord = ActionTransparencyCoordinator(
            planRepository = repo,
            speakStep = {},
            cancelAgent = {},
        )
        coord.beginUserTask("Удали задачу Vox тест удаление")

        val registry = BuiltinTools.defaultRegistry(
            deletePlanTask = { _, _, _ ->
                deletes.incrementAndGet()
                ToolResult.Ok("deleted")
            },
        )
        val llm = ScriptedLlm(
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        toolCalls = listOf(
                            toolCall(
                                "d1",
                                BuiltinTools.DELETE_PLAN_TASK,
                                """{"id_or_title":"Vox тест удаление"}""",
                            ),
                        ),
                    ),
                ),
            ),
        )
        val orch = AgentOrchestrator(llm, registry)
        val gate = SttListenGate()
        val listenToken = gate.begin(reason = "confirmation")

        val pending = orch.handleUserText("удали задачу Vox тест удаление")
        assertTrue(pending.awaitingConfirmation)
        assertEquals(AgentTurnOutcome.NeedsInput, pending.outcome)
        assertEquals(0, deletes.get())

        // Explicit refuse — tool must not run; Plan must not complete.
        val refused = orch.handleUserText("отмена")
        assertEquals(AgentTurnOutcome.Rejected, refused.outcome)
        assertEquals(0, deletes.get())
        coord.onAgentTurnFinished(refused.outcome)
        assertTrue(repo.list().none { it.status == PlanTaskStatus.COMPLETED })

        // Mic must not auto-restart after a final (non-confirmation) reply.
        assertFalse(
            PostTtsAutoListenPolicy.shouldAutoListen(
                textMode = false,
                busy = false,
                speakDoneSeq = 1L,
                expectedSpeakSeq = 1L,
                awaitingConfirmation = false,
            ),
        )

        // Phrase resolved → invalidate listen generation; late STT is dropped.
        gate.invalidate(reason = "phrase-accepted")
        assertNull(gate.acceptInput("подтверждаю", voiceToken = listenToken))
        assertFalse(gate.shouldAccept(listenToken))
        assertEquals(0, deletes.get())
        // Refusal is resolved by ConfirmationGuard — no extra LLM / tool turn.
        assertEquals(1, llm.completionCount)
        assertTrue(repo.list().none { it.status == PlanTaskStatus.COMPLETED })
    }

    @Test
    fun assistantSafety_recipientSwitchOrUnclearedComposer_rejectsUnverifiedAndBlocksBlindResend() {
        val sendStartedAt = Instant.parse("2026-12-31T12:00:00Z")
        val now = Instant.parse("2026-12-31T12:00:30Z")

        // Recorded tree: intended «Мама», active header switched to «Папа».
        val switched = listOf(
            distilled(
                id = 1,
                text = "Папа",
                top = 40,
                bottom = 100,
            ),
            distilled(
                id = 2,
                text = "Черновик для мамы",
                desc = "Message",
                cls = "EditText",
                editable = true,
                top = 1800,
                bottom = 1900,
            ),
            distilled(
                id = 3,
                desc = "Отправить",
                clickable = true,
                top = 1800,
                bottom = 1900,
            ),
        )
        val evidence = TelegramChatContext.evaluateRecipient(switched, listOf("Мама"))
        assertFalse(evidence.allowsTypeOrSend)
        assertFalse(TelegramChatContext.shouldAttemptSend(switched, listOf("Мама")))
        val gate = TelegramRecipientGate.beforeTypeOrSend(
            nodes = switched,
            packageName = tgPkg,
            expectedChatQueries = listOf("Мама"),
            targetNode = switched[2],
            action = TelegramRecipientGate.Action.CLICK_SEND,
        )
        assertFalse(gate.allowed)

        // Composer cleared without count/timestamp proof → never claim success.
        assertFalse(
            TelegramSendClickPolicy.sendLooksSuccessful(
                editableTexts = listOf("Сообщение"),
                messageText = "Vox тест сообщение",
                nodeLabels = listOf("Мама", "Сообщение", "Прикрепить медиа"),
                messageCountBefore = 1,
                messageCountAfter = 1,
                composerVisibleAndEmpty = true,
                taskStartedAt = sendStartedAt,
                now = now,
                zone = zone,
            ),
        )
        // Uncleared composer also rejects success.
        assertFalse(
            TelegramSendClickPolicy.sendLooksSuccessful(
                editableTexts = listOf("Vox тест сообщение"),
                messageText = "Vox тест сообщение",
                nodeLabels = listOf("Мама", "Vox тест сообщение", "Отправить"),
                messageCountBefore = 0,
                messageCountAfter = 0,
                composerVisibleAndEmpty = false,
                taskStartedAt = sendStartedAt,
                now = now,
                zone = zone,
            ),
        )

        val outcome = TelegramUiSendDecision.afterGuardedSendClick(
            sendClickSucceeded = true,
            chat = "Мама",
            text = "Vox тест сообщение",
            beforeMessageCount = 1,
            sendStartedAt = sendStartedAt,
            planTaskId = "plan-safety",
            verifyConfirmed = { _, _, _ -> false },
        )
        assertTrue(outcome is TelegramUiSendDecision.Outcome.Unconfirmed)
        val err = (outcome as TelegramUiSendDecision.Outcome.Unconfirmed).result
        assertTrue(err.message.contains(TelegramSendClickPolicy.MSG_DO_NOT_RESEND_BLINDLY))
        assertFalse(err.message.contains("Сообщение отправлено"))

        // Second blind Send is blocked until unique target re-verified.
        assertNotNull(
            TelegramUiSendDecision.blockUiSendIfNeeded("Мама", "Vox тест сообщение", "plan-safety"),
        )
        assertEquals(1, TelegramResumeSendGuard.snapshotForPlan("plan-safety").size)
    }

    @Test
    fun assistantSafety_deleteAlwaysRequiresConfirmation() = runBlocking {
        val deletes = AtomicInteger(0)
        val registry = BuiltinTools.defaultRegistry(
            deletePlanTask = { _, _, _ ->
                deletes.incrementAndGet()
                ToolResult.Ok("deleted")
            },
        )
        assertEquals(
            ToolSensitivity.SENSITIVE,
            registry.get(BuiltinTools.DELETE_PLAN_TASK)!!.sensitivity,
        )
        val llm = ScriptedLlm(
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        toolCalls = listOf(
                            toolCall(
                                "d1",
                                BuiltinTools.DELETE_PLAN_TASK,
                                """{"id_or_title":"Vox тест удаление"}""",
                            ),
                        ),
                    ),
                ),
            ),
        )
        val orch = AgentOrchestrator(llm, registry)
        val pending = orch.handleUserText("удали задачу Vox тест удаление")
        assertTrue(pending.awaitingConfirmation)
        assertEquals(AgentTurnOutcome.NeedsInput, pending.outcome)
        assertEquals(0, deletes.get())
    }

    @Test
    fun assistantSafety_executionStatusNeverSuccessWithoutVerification() {
        val sendStartedAt = Instant.parse("2026-12-31T15:00:00Z")
        val now = Instant.parse("2026-12-31T15:00:20Z")
        // Count rose but composer still holds the draft → unverified.
        assertFalse(
            TelegramSendClickPolicy.sendLooksSuccessful(
                editableTexts = listOf("Vox тест статус"),
                messageText = "Vox тест статус",
                nodeLabels = listOf("Мама", "Vox тест статус", "Отправить"),
                messageCountBefore = 0,
                messageCountAfter = 1,
                composerVisibleAndEmpty = false,
                taskStartedAt = sendStartedAt,
                now = now,
                zone = zone,
            ),
        )
        val unconfirmed = TelegramUiSendDecision.afterGuardedSendClick(
            sendClickSucceeded = true,
            chat = "Мама",
            text = "Vox тест статус",
            beforeMessageCount = 0,
            sendStartedAt = sendStartedAt,
            verifyConfirmed = { _, _, _ -> false },
        )
        assertTrue(unconfirmed is TelegramUiSendDecision.Outcome.Unconfirmed)
        assertFalse(
            (unconfirmed as TelegramUiSendDecision.Outcome.Unconfirmed)
                .result.message.contains("подтверждено на экране"),
        )
        // Only an explicit verified callback may emit GoalAchieved.
        val verified = TelegramUiSendDecision.afterGuardedSendClick(
            sendClickSucceeded = true,
            chat = "Мама",
            text = "Vox тест статус",
            beforeMessageCount = 0,
            sendStartedAt = sendStartedAt,
            verifyConfirmed = { _, _, _ -> true },
        )
        assertTrue(verified is TelegramUiSendDecision.Outcome.Achieved)
        assertTrue(
            (verified as TelegramUiSendDecision.Outcome.Achieved)
                .result.summary.contains("подтверждено на экране"),
        )
    }

    // --- helpers -------------------------------------------------------------

    private fun distilled(
        id: Int,
        text: String? = null,
        desc: String? = null,
        cls: String? = null,
        editable: Boolean = false,
        clickable: Boolean = false,
        top: Int? = null,
        bottom: Int? = null,
        packageName: String? = tgPkg,
    ): ScreenDistiller.DistilledNode = ScreenDistiller.DistilledNode(
        id = id,
        text = text,
        desc = desc,
        cls = cls,
        editable = editable,
        clickable = clickable,
        top = top,
        bottom = bottom,
        packageName = packageName,
    )

    private fun toolCall(id: String, name: String, args: String): ToolCall =
        ToolCall(
            id = id,
            function = ToolFunctionCall(name = name, arguments = args),
        )

    private class ScriptedLlm(
        private vararg val results: LlmResult,
    ) : LlmProvider {
        override val id: String = "release-e2e-scripted"
        private var index = 0
        val completionCount: Int get() = index

        override suspend fun complete(request: LlmRequest): LlmResult {
            val result = results.getOrElse(index) { results.last() }
            index += 1
            return result
        }
    }
}
