package ru.vox.assistant.ui.assistant

import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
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
import ru.vox.assistant.data.UnconfirmedTelegramSend
import ru.vox.core.agent.AgentOrchestrator
import ru.vox.core.agent.AgentTurnOutcome
import ru.vox.core.agent.BuiltinTools
import ru.vox.core.agent.ToolResult
import ru.vox.core.agent.TurnFailureLedger
import ru.vox.core.llm.ChatMessage
import ru.vox.core.llm.LlmProvider
import ru.vox.core.llm.LlmRequest
import ru.vox.core.llm.LlmResponse
import ru.vox.core.llm.LlmResult
import ru.vox.core.llm.ToolCall
import ru.vox.core.llm.ToolFunctionCall
import ru.vox.feature.a11y.ScreenDistiller
import ru.vox.feature.a11y.TelegramAdapter
import ru.vox.feature.a11y.TelegramChatContext
import ru.vox.feature.a11y.TelegramSendClickPolicy
import ru.vox.feature.a11y.TelegramSendPlanner

/**
 * After an unconfirmed send the Plan row may be PAUSED. Resume must not call
 * the Telegram adapter (or a second guarded UI Send) for the same chat+text
 * until the **target** chat was checked or the user explicitly asks to resend.
 */
class TelegramResumeNoBlindResendTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val zone: ZoneId = ZoneId.of("Europe/Moscow")
    private val tgPkg = TelegramAdapter.TELEGRAM_PACKAGE

    @Before
    fun setUp() {
        TelegramResumeSendGuard.reset()
        AssistRuntime.resumeGuardAllowAsk = false
    }

    @Test
    fun unconfirmedSend_doesNotArmUiRecovery() {
        val unconfirmed =
            "Отправка не подтверждена в ленте чата. " +
                TelegramSendClickPolicy.MSG_DO_NOT_RESEND_BLINDLY
        assertFalse(TelegramSendRecoveryPolicy.shouldArmUiRecovery(unconfirmed))
    }

    @Test
    fun preSendNavFailure_mayArmUiRecovery() {
        assertTrue(
            TelegramSendRecoveryPolicy.shouldArmUiRecovery(
                "Открыт Telegram — продолжаю через экран. Не найдено поле поиска.",
            ),
        )
    }

    @Test
    fun recipientGateFailure_doesNotArmUiRecovery() {
        assertFalse(
            TelegramSendRecoveryPolicy.shouldArmUiRecovery(
                TelegramAdapter.MSG_RECIPIENT_AMBIGUOUS,
            ),
        )
    }

    @Test
    fun guardedSendClickUnconfirmed_recordsPending_viaProductionDecision() {
        val started = Instant.now()
        val outcome = TelegramUiSendDecision.afterGuardedSendClick(
            sendClickSucceeded = true,
            chat = "мама",
            text = "привет",
            beforeMessageCount = 1,
            sendStartedAt = started,
            planTaskId = "plan-a",
            verifyConfirmed = { _, _, _ -> false },
        )
        assertTrue(outcome is TelegramUiSendDecision.Outcome.Unconfirmed)
        assertNotNull(TelegramResumeSendGuard.blockReason("мама", "привет"))
        assertNotNull(
            TelegramUiSendDecision.blockUiSendIfNeeded("мама", "привет"),
        )
        val snap = TelegramResumeSendGuard.snapshotForPlan("plan-a")
        assertEquals(1, snap.single().beforeMessageCount)
        assertEquals(started.toEpochMilli(), snap.single().sendStartedAtEpochMs)
    }

    @Test
    fun guardedSendClickConfirmed_emitsGoalAchieved_withJsonIdentity() {
        val outcome = TelegramUiSendDecision.afterGuardedSendClick(
            sendClickSucceeded = true,
            chat = """мама "дома"""",
            text = "привет",
            beforeMessageCount = 0,
            sendStartedAt = Instant.now(),
            verifyConfirmed = { _, _, _ -> true },
        )
        val achieved = outcome as TelegramUiSendDecision.Outcome.Achieved
        assertEquals(BuiltinTools.SEND_TELEGRAM_MESSAGE, achieved.result.identityTool)
        assertEquals(
            TurnFailureLedger.telegramIdentityArgsJson("""мама "дома""""),
            achieved.result.identityArgsJson,
        )
        assertNull(TelegramResumeSendGuard.blockReason("""мама "дома"""", "привет"))
    }

    // --- Item 1: AlreadySent evidence (count growth / timestamp), not any match ---

    @Test
    fun alreadySent_oldIdenticalMessage_asksNotCompletes() {
        val started = ZonedDateTime.of(2026, 12, 30, 18, 29, 0, 0, zone).toInstant()
        val now = ZonedDateTime.of(2026, 12, 30, 18, 30, 0, 0, zone).toInstant()
        TelegramResumeSendGuard.noteUnconfirmed(
            chat = "мама",
            text = "привет",
            planTaskId = "p1",
            beforeMessageCount = 1,
            sendStartedAt = started,
        )
        val nodes = uniqueMamaChat(
            bubbleText = "привет",
            bubbleTime = "Вчера",
            extraTime = "14:22",
        )
        val check = TelegramResumeSendGuard.evaluateScreenCheck(
            nodes = nodes,
            packageName = tgPkg,
            allowAskUser = true,
            now = now,
            zone = zone,
        )
        assertTrue(
            "old identical must not be AlreadySent: $check",
            check is TelegramResumeSendGuard.ScreenCheckResult.AskUser,
        )
        assertNotNull(TelegramResumeSendGuard.blockReason("мама", "привет"))
    }

    @Test
    fun alreadySent_incomingIdentical_asksNotCompletes() {
        val started = ZonedDateTime.of(2026, 12, 30, 18, 29, 0, 0, zone).toInstant()
        val now = ZonedDateTime.of(2026, 12, 30, 18, 30, 0, 0, zone).toInstant()
        TelegramResumeSendGuard.noteUnconfirmed(
            chat = "мама",
            text = "привет",
            planTaskId = "p1",
            beforeMessageCount = 1,
            sendStartedAt = started,
        )
        // Same count, stale clock — incoming/old bubble still visible.
        val nodes = uniqueMamaChat(bubbleText = "привет", bubbleTime = "16:22")
        val check = TelegramResumeSendGuard.evaluateScreenCheck(
            nodes = nodes,
            packageName = tgPkg,
            allowAskUser = true,
            now = now,
            zone = zone,
        )
        assertTrue(check is TelegramResumeSendGuard.ScreenCheckResult.AskUser)
        assertNotNull(TelegramResumeSendGuard.blockReason("мама", "привет"))
    }

    @Test
    fun alreadySent_longerMessageContainingText_asksNotCompletes() {
        val started = ZonedDateTime.of(2026, 12, 30, 18, 29, 0, 0, zone).toInstant()
        val now = ZonedDateTime.of(2026, 12, 30, 18, 30, 0, 0, zone).toInstant()
        TelegramResumeSendGuard.noteUnconfirmed(
            chat = "мама",
            text = "привет",
            planTaskId = "p1",
            beforeMessageCount = 1,
            sendStartedAt = started,
        )
        val nodes = uniqueMamaChat(
            bubbleText = "привет от мамы давно",
            bubbleTime = "12:00",
        )
        val check = TelegramResumeSendGuard.evaluateScreenCheck(
            nodes = nodes,
            packageName = tgPkg,
            allowAskUser = true,
            now = now,
            zone = zone,
        )
        assertTrue(
            "substring match must not be AlreadySent: $check",
            check is TelegramResumeSendGuard.ScreenCheckResult.AskUser,
        )
        assertNotNull(TelegramResumeSendGuard.blockReason("мама", "привет"))
    }

    @Test
    fun alreadySent_realNewMessage_countGrowth_resolvesDone() {
        val started = ZonedDateTime.of(2026, 12, 30, 18, 29, 10, 0, zone).toInstant()
        val now = ZonedDateTime.of(2026, 12, 30, 18, 29, 45, 0, zone).toInstant()
        TelegramResumeSendGuard.noteUnconfirmed(
            chat = "мама",
            text = "привет",
            planTaskId = "p1",
            beforeMessageCount = 0,
            sendStartedAt = started,
        )
        val nodes = uniqueMamaChat(bubbleText = "привет", bubbleTime = "18:29")
        val check = TelegramResumeSendGuard.evaluateScreenCheck(
            nodes = nodes,
            packageName = tgPkg,
            allowAskUser = true,
            now = now,
            zone = zone,
        )
        assertTrue(check is TelegramResumeSendGuard.ScreenCheckResult.AlreadySent)
        assertNull(TelegramResumeSendGuard.blockReason("мама", "привет"))
    }

    @Test
    fun alreadySent_textAbsent_unlocksTargetChatOpen() {
        TelegramResumeSendGuard.noteUnconfirmed(
            chat = "мама",
            text = "привет",
            planTaskId = "p1",
            beforeMessageCount = 0,
            sendStartedAt = Instant.now(),
        )
        val nodes = uniqueMamaChat(bubbleText = null)
        val evidence = TelegramChatContext.evaluateRecipient(
            nodes,
            TelegramSendPlanner.chatSearchQueries("мама"),
        )
        assertEquals(TelegramChatContext.RecipientStatus.UNIQUE, evidence.status)
        assertTrue(evidence.allowsTypeOrSend)
        val check = TelegramResumeSendGuard.evaluateScreenCheck(
            nodes = nodes,
            packageName = tgPkg,
            allowAskUser = true,
        )
        assertTrue(
            "expected TargetChatOpen, got $check",
            check is TelegramResumeSendGuard.ScreenCheckResult.TargetChatOpen,
        )
        assertNull(TelegramResumeSendGuard.blockReason("мама", "привет"))
    }

    // --- Item 2: pending scoped to Plan entry ---

    @Test
    fun planScoped_completingOneLeavesOtherProtected_afterRestart() = runBlocking {
        val repo = PlanRepository(File(tmp.root, PlanRepository.FILE_NAME))
        val mama = repo.add(title = "Мама", details = "напиши маме привет").requireOk()
        val papa = repo.add(title = "Папа", details = "напиши папе пока").requireOk()
        repo.edit(mama.id, status = PlanTaskStatus.PAUSED).requireOk()
        repo.edit(papa.id, status = PlanTaskStatus.PAUSED).requireOk()

        TelegramResumeSendGuard.noteUnconfirmed(
            "мама",
            "привет",
            planTaskId = mama.id,
            beforeMessageCount = 0,
            sendStartedAt = Instant.now(),
        )
        TelegramResumeSendGuard.noteUnconfirmed(
            "папа",
            "пока",
            planTaskId = papa.id,
            beforeMessageCount = 1,
            sendStartedAt = Instant.now(),
        )
        repo.setUnconfirmedTelegramSends(mama.id, TelegramResumeSendGuard.snapshotForPlan(mama.id))
        repo.setUnconfirmedTelegramSends(papa.id, TelegramResumeSendGuard.snapshotForPlan(papa.id))
        assertEquals(1, repo.find(mama.id)!!.unconfirmedTelegramSends.size)
        assertEquals(1, repo.find(papa.id)!!.unconfirmedTelegramSends.size)

        val coord = ActionTransparencyCoordinator(
            planRepository = repo,
            speakStep = {},
            cancelAgent = {},
        )
        // Complete Мама only — Папа must stay protected.
        coord.beginUserTask(mama.details, planTaskId = mama.id)
        TelegramResumeSendGuard.noteVerified("мама", "привет", mama.id)
        coord.onAgentTurnFinished(AgentTurnOutcome.Completed)
        assertTrue(repo.find(mama.id)!!.unconfirmedTelegramSends.isEmpty())
        assertNull(TelegramResumeSendGuard.blockReason("мама", "привет"))
        assertNotNull(TelegramResumeSendGuard.blockReason("папа", "пока"))
        assertEquals(1, repo.find(papa.id)!!.unconfirmedTelegramSends.size)

        // Process restart: wipe memory, restore Папа only — Мама stays clear.
        TelegramResumeSendGuard.reset()
        val papaPaused = repo.find(papa.id)!!
        TelegramResumeSendGuard.restoreFromPlan(papa.id, papaPaused.unconfirmedTelegramSends)
        assertNotNull(TelegramResumeSendGuard.blockReason("папа", "пока"))
        assertNull(TelegramResumeSendGuard.blockReason("мама", "привет"))

        // Restoring Мама (empty) must not drop Папа.
        TelegramResumeSendGuard.restoreFromPlan(mama.id, emptyList())
        assertNotNull(TelegramResumeSendGuard.blockReason("папа", "пока"))
    }

    @Test
    fun planScoped_deletingOneLeavesOtherProtected() = runBlocking {
        val repo = PlanRepository(File(tmp.root, PlanRepository.FILE_NAME))
        val mama = repo.add(title = "Мама", details = "tg мама").requireOk()
        val papa = repo.add(title = "Папа", details = "tg папа").requireOk()
        val coord = ActionTransparencyCoordinator(
            planRepository = repo,
            speakStep = {},
            cancelAgent = {},
        )
        TelegramResumeSendGuard.noteUnconfirmed("мама", "привет", planTaskId = mama.id)
        TelegramResumeSendGuard.noteUnconfirmed("папа", "пока", planTaskId = papa.id)
        repo.setUnconfirmedTelegramSends(mama.id, TelegramResumeSendGuard.snapshotForPlan(mama.id))
        repo.setUnconfirmedTelegramSends(papa.id, TelegramResumeSendGuard.snapshotForPlan(papa.id))

        assertTrue(coord.deletePlanTaskFromUi(mama.id).isOk)
        assertNull(TelegramResumeSendGuard.blockReason("мама", "привет"))
        assertNotNull(TelegramResumeSendGuard.blockReason("папа", "пока"))
        assertEquals(1, repo.find(papa.id)!!.unconfirmedTelegramSends.size)
    }

    // --- Item 3: AskUser only when resuming that send ---

    @Test
    fun askUser_skippedOnUnrelatedTelegramRead_whenNotResuming() {
        TelegramResumeSendGuard.noteUnconfirmed(
            "мама",
            "привет",
            planTaskId = "p1",
            beforeMessageCount = 1,
            sendStartedAt = Instant.now(),
        )
        // Ambiguous list-ish screen (two Мама rows) while navigating elsewhere.
        val ambiguous = listOf(
            node(1, text = "Мама", clickable = true, editable = false, top = 200, bottom = 280),
            node(2, text = "Мама", clickable = true, editable = false, top = 300, bottom = 380),
            node(3, text = "Поиск", editable = true, top = 40),
        )
        val noAsk = TelegramResumeSendGuard.evaluateScreenCheck(
            nodes = ambiguous,
            packageName = tgPkg,
            allowAskUser = false,
        )
        assertEquals(TelegramResumeSendGuard.ScreenCheckResult.NoMatch, noAsk)

        val ask = TelegramResumeSendGuard.evaluateScreenCheck(
            nodes = ambiguous,
            packageName = tgPkg,
            allowAskUser = true,
        )
        assertTrue(ask is TelegramResumeSendGuard.ScreenCheckResult.AskUser)
    }

    // --- Item 4: TargetChatOpen without explicit-resend fallback ---

    @Test
    fun resumeAfterUnconfirmed_blocksUntilUniqueTargetChatOpen() = runBlocking {
        var adapterCalls = 0
        val registry = BuiltinTools.defaultRegistry(
            sendTelegram = { chat, text ->
                TelegramResumeSendGuard.blockReason(chat, text)?.let {
                    return@defaultRegistry ToolResult.Err(it)
                }
                adapterCalls++
                if (adapterCalls == 1) {
                    TelegramResumeSendGuard.noteUnconfirmed(
                        chat = chat,
                        text = text,
                        beforeMessageCount = 0,
                        sendStartedAt = Instant.now(),
                    )
                    ToolResult.Ok(
                        "Отправка не подтверждена в ленте чата. " +
                            TelegramSendClickPolicy.MSG_DO_NOT_RESEND_BLINDLY,
                    )
                } else {
                    ToolResult.Ok(
                        "Текст убран из поля ввода после Отправить — похоже, сообщение ушло.",
                    )
                }
            },
        )
        val history = mutableListOf<ChatMessage>()
        val first = AgentOrchestrator(
            ScriptedLlm(
                toolCalls(
                    BuiltinTools.SEND_TELEGRAM_MESSAGE,
                    """{"chat":"мама","text":"привет"}""",
                ),
                text("Не подтверждено."),
            ),
            registry,
        ).handleUserText("напиши маме привет", history = history)
        assertEquals(AgentTurnOutcome.Failed, first.outcome)
        assertEquals(1, adapterCalls)

        AgentOrchestrator(
            ScriptedLlm(
                toolCalls(
                    BuiltinTools.SEND_TELEGRAM_MESSAGE,
                    """{"chat":"мама","text":"привет"}""",
                ),
                text("Отправил."),
            ),
            registry,
        ).handleUserText("продолжи", history = history)
        assertEquals(1, adapterCalls)

        val listOnly = listOf(
            ScreenDistiller.DistilledNode(
                id = 1,
                text = "Мама",
                cls = "TextView",
                clickable = true,
            ),
        )
        val noMatch = TelegramResumeSendGuard.evaluateScreenCheck(
            nodes = listOnly,
            packageName = "com.android.launcher",
        )
        assertEquals(TelegramResumeSendGuard.ScreenCheckResult.NoMatch, noMatch)
        assertNotNull(TelegramResumeSendGuard.blockReason("мама", "привет"))

        val openChat = uniqueMamaChat(bubbleText = null)
        val evidence = TelegramChatContext.evaluateRecipient(
            openChat,
            TelegramSendPlanner.chatSearchQueries("мама"),
        )
        assertEquals(TelegramChatContext.RecipientStatus.UNIQUE, evidence.status)
        assertTrue(evidence.allowsTypeOrSend)
        val check = TelegramResumeSendGuard.evaluateScreenCheck(openChat, tgPkg)
        assertTrue(
            "must unlock via TargetChatOpen without explicit resend, got $check",
            check is TelegramResumeSendGuard.ScreenCheckResult.TargetChatOpen,
        )
        assertNull(TelegramResumeSendGuard.blockReason("мама", "привет"))

        val after = AgentOrchestrator(
            ScriptedLlm(
                toolCalls(
                    BuiltinTools.SEND_TELEGRAM_MESSAGE,
                    """{"chat":"мама","text":"привет"}""",
                ),
                text("Отправил."),
            ),
            registry,
        ).handleUserText("продолжи", history = history)
        assertEquals(2, adapterCalls)
        assertEquals(AgentTurnOutcome.Completed, after.outcome)
    }

    @Test
    fun voiceResumeAfterRestart_blocksAdapterAndUiForSamePlan() = runBlocking {
        val file = File(tmp.root, PlanRepository.FILE_NAME)
        val first = ActionTransparencyCoordinator(PlanRepository(file), {}, {})
        first.beginUserTask("Напиши маме в Telegram привет")
        val id = first.activePlanTaskId()!!
        var calls = 0
        suspend fun attempt(coord: ActionTransparencyCoordinator) =
            TelegramResumeSendGuard.dispatch(
                "мама",
                "привет",
                coord.activePlanTaskId(),
            ) {
                calls++
                TelegramResumeSendGuard.noteUnconfirmed("мама", "привет", coord.activePlanTaskId())
                coord.persistUnconfirmedTelegramSends()
                ToolResult.Err(TelegramSendClickPolicy.MSG_DO_NOT_RESEND_BLINDLY)
            }
        attempt(first)
        first.onAgentTurnFinished(AgentTurnOutcome.Failed)
        first.awaitDurablePlanWritesForTest()
        TelegramResumeSendGuard.reset()

        val repo = PlanRepository(file)
        repo.ensureLoadedAsync()
        val resumed = ActionTransparencyCoordinator(repo, {}, {})
        assertEquals(PlanTaskStatus.PAUSED, repo.find(id)!!.status)
        assertTrue(resumed.resumePlanTask(null) is ToolResult.Ok)
        assertEquals(id, resumed.activePlanTaskId())
        assertTrue(attempt(resumed) is ToolResult.Err)
        assertEquals(1, calls)
        assertNotNull(TelegramUiSendDecision.blockUiSendIfNeeded("мама", "привет", id))
        assertEquals(1, repo.list().size)
    }

    @Test
    fun onlyActivePlanCanUnlockItsOwnSend() {
        for (id in listOf("a", "b")) TelegramResumeSendGuard.noteUnconfirmed("мама", "привет", id)
        TelegramResumeSendGuard.noteUserText("Не отправь ещё раз", "a")
        TelegramResumeSendGuard.noteUserText("Проверь ещё раз", "a")
        assertNotNull(TelegramResumeSendGuard.blockReason("мама", "привет", "a"))
        TelegramResumeSendGuard.noteUserText("Отправь ещё раз!", "a")
        assertNull(TelegramResumeSendGuard.blockReason("мама", "привет", "a"))
        assertNotNull(TelegramResumeSendGuard.blockReason("мама", "привет", "b"))
        TelegramResumeSendGuard.evaluateScreenCheck(
            uniqueMamaChat(bubbleText = null),
            tgPkg,
            planTaskId = "a",
        )
        assertNotNull(TelegramResumeSendGuard.blockReason("мама", "привет", "b"))
    }

    @Test
    fun queuedSendAfterScreenVerificationDoesNotDispatchTwice() = runBlocking {
        TelegramResumeSendGuard.noteUnconfirmed("мама", "привет", "p")
        val verified = TelegramResumeSendGuard.evaluateScreenCheck(
            uniqueMamaChat(bubbleText = "привет"),
            tgPkg,
            planTaskId = "p",
        ) as TelegramResumeSendGuard.ScreenCheckResult.AlreadySent
        val receipts = TelegramResumeSendGuard.TurnReceipts()
        receipts.remember("p", verified.chat, verified.text)
        val result = TelegramResumeSendGuard.dispatch("Мама", "Привет", "p", receipts) {
            error("adapter must not resend a verified message")
        }
        assertTrue(result is ToolResult.GoalAchieved)
        assertFalse(receipts.contains("p", "мама", "другой текст"))
        assertFalse(receipts.contains("other", "мама", "привет"))
    }

    @Test
    fun swappedArgumentsCannotBypassAdapterGuard() = runBlocking {
        TelegramResumeSendGuard.noteUnconfirmed("мама", "Как твои дела?", "p")
        val result = TelegramResumeSendGuard.dispatch("Как твои дела?", "мама", "p") {
            error("adapter must not run")
        }
        assertTrue(result is ToolResult.Err)
    }

    @Test
    fun explicitResendUnlocksAdapter_separately() {
        TelegramResumeSendGuard.noteUnconfirmed("мама", "привет")
        assertTrue(TelegramResumeSendGuard.blockReason("мама", "привет") != null)
        TelegramResumeSendGuard.noteUserText("отправь ещё раз")
        assertEquals(null, TelegramResumeSendGuard.blockReason("мама", "привет"))
    }

    @Test
    fun multiPending_papaDoesNotEraseMama() {
        TelegramResumeSendGuard.noteUnconfirmed("мама", "привет")
        TelegramResumeSendGuard.noteUnconfirmed("папа", "пока")
        assertEquals(2, TelegramResumeSendGuard.pendingCount())
        assertNotNull(TelegramResumeSendGuard.blockReason("мама", "привет"))
        assertNotNull(TelegramResumeSendGuard.blockReason("папа", "пока"))
        TelegramResumeSendGuard.noteVerified("папа", "пока")
        assertEquals(1, TelegramResumeSendGuard.pendingCount())
        assertNotNull(TelegramResumeSendGuard.blockReason("мама", "привет"))
    }

    @Test
    fun planPersist_survivesRestartRestore() = runBlocking {
        val repo = PlanRepository(File(tmp.root, PlanRepository.FILE_NAME))
        val coord = ActionTransparencyCoordinator(
            planRepository = repo,
            speakStep = {},
            cancelAgent = {},
        )
        coord.beginUserTask("напиши маме в телеграм привет")
        val id = repo.list().single().id
        TelegramResumeSendGuard.noteUnconfirmed(
            "мама",
            "привет",
            planTaskId = id,
            beforeMessageCount = 2,
            sendStartedAt = Instant.ofEpochMilli(1_700_000_000_000L),
        )
        coord.persistUnconfirmedTelegramSends()
        val stored = repo.find(id)!!.unconfirmedTelegramSends.single()
        assertEquals(2, stored.beforeMessageCount)
        assertEquals(1_700_000_000_000L, stored.sendStartedAtEpochMs)

        TelegramResumeSendGuard.reset()
        assertFalse(TelegramResumeSendGuard.hasPending())
        val paused = repo.edit(id, status = PlanTaskStatus.PAUSED).requireOk()
        TelegramResumeSendGuard.restoreFromPlan(id, paused.unconfirmedTelegramSends)
        assertNotNull(TelegramResumeSendGuard.blockReason("мама", "привет"))
        assertEquals(2, TelegramResumeSendGuard.snapshotForPlan(id).single().beforeMessageCount)

        coord.beginUserTask(paused.details, planTaskId = id)
        assertNotNull(TelegramResumeSendGuard.blockReason("мама", "привет"))
        assertTrue(AssistRuntime.resumeGuardAllowAsk)

        coord.onAgentTurnFinished(AgentTurnOutcome.Completed)
        assertEquals(PlanTaskStatus.PAUSED, repo.find(id)!!.status)
        assertEquals(1, repo.find(id)!!.unconfirmedTelegramSends.size)
    }

    @Test
    fun planDelete_clearsOnlyThatPlansUnconfirmed() = runBlocking {
        val repo = PlanRepository(File(tmp.root, PlanRepository.FILE_NAME))
        val coord = ActionTransparencyCoordinator(
            planRepository = repo,
            speakStep = {},
            cancelAgent = {},
        )
        coord.beginUserTask("tg")
        val id = repo.list().single().id
        TelegramResumeSendGuard.noteUnconfirmed("мама", "hi", planTaskId = id)
        coord.persistUnconfirmedTelegramSends()
        assertTrue(coord.deletePlanTaskFromUi(id).isOk)
        assertFalse(TelegramResumeSendGuard.hasPending())
    }

    @Test
    fun snapshotForPlan_redactsInToString() {
        TelegramResumeSendGuard.noteUnconfirmed("мама", "секретное сообщение", planTaskId = "p")
        assertFalse(
            TelegramResumeSendGuard.toString().contains("секретное"),
        )
        val p = UnconfirmedTelegramSend("мама", "секретное сообщение")
        assertTrue(p.textNorm.contains("секретное")) // stored, but not for logs
    }

    private fun uniqueMamaChat(
        bubbleText: String?,
        bubbleTime: String? = null,
        extraTime: String? = null,
    ): List<ScreenDistiller.DistilledNode> {
        val nodes = mutableListOf(
            node(
                id = 1,
                text = "Мама",
                editable = false,
                clickable = false,
                top = 40,
                bottom = 100,
                packageName = tgPkg,
            ),
        )
        var nextId = 2
        if (bubbleText != null) {
            if (bubbleTime != null) {
                nodes += node(
                    id = nextId++,
                    text = bubbleTime,
                    editable = false,
                    top = 280,
                    bottom = 320,
                    packageName = tgPkg,
                )
            }
            if (extraTime != null) {
                nodes += node(
                    id = nextId++,
                    text = extraTime,
                    editable = false,
                    top = 320,
                    bottom = 360,
                    packageName = tgPkg,
                )
            }
            nodes += node(
                id = nextId++,
                text = bubbleText,
                editable = false,
                top = 400,
                bottom = 480,
                packageName = tgPkg,
            )
        }
        nodes += node(
            id = nextId,
            text = "Сообщение",
            desc = "Message",
            cls = "EditText",
            editable = true,
            clickable = true,
            top = 1800,
            bottom = 1900,
            packageName = tgPkg,
        )
        return nodes
    }

    private fun node(
        id: Int,
        text: String? = null,
        desc: String? = null,
        cls: String = "TextView",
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

    private fun toolCalls(name: String, args: String): LlmResult = LlmResult.Success(
        LlmResponse(
            message = ChatMessage(
                role = "assistant",
                toolCalls = listOf(
                    ToolCall(
                        id = name,
                        function = ToolFunctionCall(name = name, arguments = args),
                    ),
                ),
            ),
        ),
    )

    private fun text(content: String): LlmResult =
        LlmResult.Success(LlmResponse(message = ChatMessage(role = "assistant", content = content)))

    private class ScriptedLlm(private vararg val results: LlmResult) : LlmProvider {
        override val id: String = "scripted"
        private var index = 0
        override suspend fun complete(request: LlmRequest): LlmResult {
            val i = index
            index++
            return results.getOrElse(i) { results.last() }
        }
    }
}
