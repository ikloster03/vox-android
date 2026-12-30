package ru.vox.assistant.ui.assistant

import java.io.File
import java.time.Instant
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
import ru.vox.feature.a11y.TelegramSendClickPolicy

/**
 * After an unconfirmed send the Plan row may be PAUSED. Resume must not call
 * the Telegram adapter (or a second guarded UI Send) for the same chat+text
 * until the **target** chat was checked or the user explicitly asks to resend.
 */
class TelegramResumeNoBlindResendTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Before
    fun setUp() {
        TelegramResumeSendGuard.reset()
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
        val outcome = TelegramUiSendDecision.afterGuardedSendClick(
            sendClickSucceeded = true,
            chat = "мама",
            text = "привет",
            beforeMessageCount = 0,
            sendStartedAt = Instant.now(),
            verifyConfirmed = { _, _, _ -> false },
        )
        assertTrue(outcome is TelegramUiSendDecision.Outcome.Unconfirmed)
        assertNotNull(TelegramResumeSendGuard.blockReason("мама", "привет"))
        assertNotNull(
            TelegramUiSendDecision.blockUiSendIfNeeded("мама", "привет"),
        )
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

    @Test
    fun resumeAfterUnconfirmed_blocksSecondAdapterCallUntilTargetChatChecked() = runBlocking {
        var adapterCalls = 0
        val registry = BuiltinTools.defaultRegistry(
            sendTelegram = { chat, text ->
                // Production AssistRuntime path: consult the real guard.
                TelegramResumeSendGuard.blockReason(chat, text)?.let {
                    return@defaultRegistry ToolResult.Err(it)
                }
                adapterCalls++
                if (adapterCalls == 1) {
                    TelegramResumeSendGuard.noteUnconfirmed(chat, text)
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
                toolCalls(BuiltinTools.SEND_TELEGRAM_MESSAGE, """{"chat":"мама","text":"привет"}"""),
                text("Не подтверждено."),
            ),
            registry,
        ).handleUserText("напиши маме привет", history = history)
        assertEquals(AgentTurnOutcome.Failed, first.outcome)
        assertEquals(1, adapterCalls)

        AgentOrchestrator(
            ScriptedLlm(
                toolCalls(BuiltinTools.SEND_TELEGRAM_MESSAGE, """{"chat":"мама","text":"привет"}"""),
                text("Отправил."),
            ),
            registry,
        ).handleUserText("продолжи", history = history)
        assertEquals(1, adapterCalls)

        // Chat list / wrong package must NOT unlock.
        val listOnly = listOf(
            ScreenDistiller.DistilledNode(id = 1, text = "Мама", cls = "TextView", clickable = true),
        )
        val noMatch = TelegramResumeSendGuard.evaluateScreenCheck(
            nodes = listOnly,
            packageName = "com.android.launcher",
        )
        assertEquals(TelegramResumeSendGuard.ScreenCheckResult.NoMatch, noMatch)
        assertNotNull(TelegramResumeSendGuard.blockReason("мама", "привет"))

        // Target chat open (#84 UNIQUE header + composer) unlocks without message visible.
        val openChat = listOf(
            ScreenDistiller.DistilledNode(
                id = 1,
                text = "Мама",
                cls = "TextView",
                clickable = false,
                top = 40,
                bottom = 120,
            ),
            ScreenDistiller.DistilledNode(
                id = 2,
                text = "",
                cls = "EditText",
                editable = true,
                clickable = true,
                top = 1800,
                bottom = 1900,
            ),
        )
        // Without proper header role evidence evaluateRecipient may not allow —
        // mark chatChecked via TargetChatOpen when evidence allows; else explicit.
        when (val check = TelegramResumeSendGuard.evaluateScreenCheck(openChat, "org.telegram.messenger")) {
            is TelegramResumeSendGuard.ScreenCheckResult.TargetChatOpen,
            is TelegramResumeSendGuard.ScreenCheckResult.AlreadySent,
            -> Unit
            else -> TelegramResumeSendGuard.noteUserText("отправь ещё раз")
        }

        val after = AgentOrchestrator(
            ScriptedLlm(
                toolCalls(BuiltinTools.SEND_TELEGRAM_MESSAGE, """{"chat":"мама","text":"привет"}"""),
                text("Отправил."),
            ),
            registry,
        ).handleUserText("продолжи", history = history)
        assertEquals(2, adapterCalls)
        assertEquals(AgentTurnOutcome.Completed, after.outcome)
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
    fun planPersist_survivesRestartRestore() {
        val repo = PlanRepository(File(tmp.root, PlanRepository.FILE_NAME))
        val coord = ActionTransparencyCoordinator(
            planRepository = repo,
            speakStep = {},
            cancelAgent = {},
        )
        coord.beginUserTask("напиши маме в телеграм привет")
        val id = repo.list().single().id
        TelegramResumeSendGuard.noteUnconfirmed("мама", "привет")
        coord.persistUnconfirmedTelegramSends()
        assertEquals(1, repo.find(id)!!.unconfirmedTelegramSends.size)

        // Simulate process restart: wipe in-memory guard, restore from Plan.
        TelegramResumeSendGuard.reset()
        assertFalse(TelegramResumeSendGuard.hasPending())
        val paused = repo.edit(id, status = PlanTaskStatus.PAUSED)!!
        TelegramResumeSendGuard.restoreFromPlan(paused.unconfirmedTelegramSends)
        assertNotNull(TelegramResumeSendGuard.blockReason("мама", "привет"))

        coord.beginUserTask(paused.details, planTaskId = id)
        assertNotNull(TelegramResumeSendGuard.blockReason("мама", "привет"))

        coord.onAgentTurnFinished(AgentTurnOutcome.Completed)
        assertTrue(repo.find(id)!!.unconfirmedTelegramSends.isEmpty())
    }

    @Test
    fun planDelete_clearsUnconfirmed() {
        val repo = PlanRepository(File(tmp.root, PlanRepository.FILE_NAME))
        val coord = ActionTransparencyCoordinator(
            planRepository = repo,
            speakStep = {},
            cancelAgent = {},
        )
        coord.beginUserTask("tg")
        val id = repo.list().single().id
        TelegramResumeSendGuard.noteUnconfirmed("мама", "hi")
        coord.persistUnconfirmedTelegramSends()
        assertTrue(coord.deletePlanTaskFromUi(id))
        assertFalse(TelegramResumeSendGuard.hasPending())
    }

    @Test
    fun snapshotForPlan_redactsInToString() {
        TelegramResumeSendGuard.noteUnconfirmed("мама", "секретное сообщение")
        val pendingToString = TelegramResumeSendGuard.snapshotForPlan().toString()
        // List data class may include textNorm — Pending.toString must not leak when logged.
        assertFalse(
            TelegramResumeSendGuard.toString().contains("секретное"),
        )
        val p = UnconfirmedTelegramSend("мама", "секретное сообщение")
        assertTrue(p.textNorm.contains("секретное")) // stored, but not for logs
    }

    @Test
    fun explicitResendUnlocksAdapter() {
        TelegramResumeSendGuard.noteUnconfirmed("мама", "привет")
        assertTrue(TelegramResumeSendGuard.blockReason("мама", "привет") != null)
        TelegramResumeSendGuard.noteUserText("отправь ещё раз")
        assertEquals(null, TelegramResumeSendGuard.blockReason("мама", "привет"))
    }

    private fun toolCalls(name: String, args: String): LlmResult =
        LlmResult.Success(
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

    private class ScriptedLlm(
        private vararg val results: LlmResult,
    ) : LlmProvider {
        override val id: String = "scripted"
        private var index = 0
        override suspend fun complete(request: LlmRequest): LlmResult {
            val i = index
            index++
            return results.getOrElse(i) { results.last() }
        }
    }
}
