package ru.vox.assistant.ui.assistant

import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ru.vox.assistant.data.PlanRepository
import ru.vox.assistant.data.PlanTaskStatus
import ru.vox.core.agent.AgentOrchestrator
import ru.vox.core.agent.AgentTurnOutcome
import ru.vox.core.agent.BuiltinTools
import ru.vox.core.agent.ToolResult
import ru.vox.core.llm.ChatMessage
import ru.vox.core.llm.LlmProvider
import ru.vox.core.llm.LlmRequest
import ru.vox.core.llm.LlmResponse
import ru.vox.core.llm.LlmResult
import ru.vox.core.llm.ToolCall
import ru.vox.core.llm.ToolFunctionCall
import ru.vox.feature.a11y.TelegramAdapter
import ru.vox.feature.a11y.TelegramSendClickPolicy

/**
 * After an unconfirmed send the Plan row may be PAUSED. Resume must not call
 * the Telegram adapter again for the same chat+text until the chat was checked
 * or the user explicitly asked to send again.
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
    fun resumeAfterUnconfirmed_blocksSecondAdapterCallUntilScreenChecked() = runBlocking {
        var adapterCalls = 0
        val registry = BuiltinTools.defaultRegistry(
            sendTelegram = { chat, text ->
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
            readScreen = { ToolResult.Ok("""[{"id":1,"text":"Мама"}]""") },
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

        // Plan resume / «продолжи» without checking the chat — adapter must not run.
        val blocked = AgentOrchestrator(
            ScriptedLlm(
                toolCalls(BuiltinTools.SEND_TELEGRAM_MESSAGE, """{"chat":"мама","text":"привет"}"""),
                text("Отправил."),
            ),
            registry,
        ).handleUserText("продолжи", history = history)
        assertEquals(1, adapterCalls)
        assertEquals(AgentTurnOutcome.Failed, blocked.outcome)

        TelegramResumeSendGuard.noteChatChecked()
        val afterCheck = AgentOrchestrator(
            ScriptedLlm(
                toolCalls(BuiltinTools.SEND_TELEGRAM_MESSAGE, """{"chat":"мама","text":"привет"}"""),
                text("Отправил."),
            ),
            registry,
        ).handleUserText("продолжи", history = history)
        assertEquals(2, adapterCalls)
        assertEquals(AgentTurnOutcome.Completed, afterCheck.outcome)
    }

    @Test
    fun planResumePath_alsoBlocksUntilChatChecked() = runBlocking {
        var adapterCalls = 0
        val registry = BuiltinTools.defaultRegistry(
            sendTelegram = { chat, text ->
                TelegramResumeSendGuard.blockReason(chat, text)?.let {
                    return@defaultRegistry ToolResult.Err(it)
                }
                adapterCalls++
                TelegramResumeSendGuard.noteUnconfirmed(chat, text)
                ToolResult.Ok(
                    "Отправка не подтверждена в ленте чата. " +
                        TelegramSendClickPolicy.MSG_DO_NOT_RESEND_BLINDLY,
                )
            },
        )
        val repo = PlanRepository(File(tmp.root, PlanRepository.FILE_NAME))
        val coord = ActionTransparencyCoordinator(
            planRepository = repo,
            speakStep = {},
            cancelAgent = {},
        )
        coord.beginUserTask("напиши маме в телеграм привет")
        val id = repo.list().single().id
        val first = AgentOrchestrator(
            ScriptedLlm(
                toolCalls(BuiltinTools.SEND_TELEGRAM_MESSAGE, """{"chat":"мама","text":"привет"}"""),
                text("Не подтверждено."),
            ),
            registry,
        ).handleUserText("напиши маме привет")
        coord.onAgentTurnFinished(first.outcome)
        assertEquals(PlanTaskStatus.PAUSED, repo.find(id)!!.status)
        assertEquals(1, adapterCalls)

        val resume = coord.prepareUiResume(repo.find(id)!!)
        coord.beginUserTask(resume.agentText, planTaskId = resume.planTaskId)
        AgentOrchestrator(
            ScriptedLlm(
                toolCalls(BuiltinTools.SEND_TELEGRAM_MESSAGE, """{"chat":"мама","text":"привет"}"""),
                text("Отправил."),
            ),
            registry,
        ).handleUserText(resume.agentText)
        assertEquals(
            "Plan resume must not call the adapter again before chat check",
            1,
            adapterCalls,
        )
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
