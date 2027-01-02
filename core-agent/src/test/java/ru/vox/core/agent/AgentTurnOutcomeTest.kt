package ru.vox.core.agent

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.core.llm.ChatMessage
import ru.vox.core.llm.LlmProvider
import ru.vox.core.llm.LlmRequest
import ru.vox.core.llm.LlmResponse
import ru.vox.core.llm.LlmResult
import ru.vox.core.llm.ToolCall
import ru.vox.core.llm.ToolFunctionCall

/**
 * Regressions for explicit [AgentTurnOutcome]: confirmed tool errors and user
 * rejection must never look like success to Plan / recipes / session policy.
 */
class AgentTurnOutcomeTest {

    @Test
    fun confirmedToolError_isFailed_recoverable_noRecipe() = runBlocking {
        var ran = false
        val registry = BuiltinTools.defaultRegistry(
            forgetFact = {
                ran = true
                ToolResult.Err("storage unavailable")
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
                                    name = BuiltinTools.FORGET_FACT,
                                    arguments = """{"query":"жена"}""",
                                ),
                            ),
                        ),
                    ),
                ),
            ),
        )
        val orch = AgentOrchestrator(llm, registry)
        assertTrue(orch.handleUserText("забудь факт про жену").awaitingConfirmation)

        val confirmed = orch.handleUserText("подтверждаю")
        assertTrue(ran)
        assertEquals(AgentTurnOutcome.Failed, confirmed.outcome)
        assertFalse(confirmed.outcome.marksPlanCompleted)
        assertFalse(confirmed.outcome.allowsRecipePersist)
        assertFalse(confirmed.recordActionMemory)
        assertTrue(confirmed.error != null || confirmed.assistantText!!.contains("Ошибка"))
        // Not stalled / exhausted — run stays recoverable for a later retry.
        assertFalse(confirmed.stalled)
        assertFalse(confirmed.stepBudgetExhausted)
    }

    @Test
    fun userRejectsPendingAction_isRejected_noTool_noCompletion() = runBlocking {
        var ran = false
        val registry = BuiltinTools.defaultRegistry(
            forgetFact = {
                ran = true
                ToolResult.Ok("forgot")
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
                                    name = BuiltinTools.FORGET_FACT,
                                    arguments = """{"query":"жена"}""",
                                ),
                            ),
                        ),
                    ),
                ),
            ),
        )
        val orch = AgentOrchestrator(llm, registry)
        assertTrue(orch.handleUserText("забудь факт про жену").awaitingConfirmation)

        val denied = orch.handleUserText("отмена")
        assertFalse(ran)
        assertEquals(AgentTurnOutcome.Rejected, denied.outcome)
        assertEquals(AgentUserCopy.cancelled(AgentLocale.RU), denied.assistantText)
        assertTrue(denied.toolsUsed.isEmpty())
        assertFalse(denied.outcome.marksPlanCompleted)
        assertFalse(denied.outcome.allowsRecipePersist)
        assertNull(denied.error)
    }

    @Test
    fun awaitingConfirmation_isNeedsInput() = runBlocking {
        val registry = BuiltinTools.defaultRegistry(
            forgetFact = { ToolResult.Ok("forgot") },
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
                                    name = BuiltinTools.FORGET_FACT,
                                    arguments = """{"query":"жена"}""",
                                ),
                            ),
                        ),
                    ),
                ),
            ),
        )
        val pending = AgentOrchestrator(llm, registry).handleUserText("забудь факт про жену")
        assertEquals(AgentTurnOutcome.NeedsInput, pending.outcome)
        assertTrue(pending.awaitingConfirmation)
        assertFalse(pending.outcome.marksPlanCompleted)
        assertFalse(pending.outcome.reportsAsFailure)
    }

    @Test
    fun localTimeAnswer_isCompleted() = runBlocking {
        val llm = ScriptedLlm(
            LlmResult.Success(
                LlmResponse(message = ChatMessage(role = "assistant", content = "should not run")),
            ),
        )
        val result = AgentOrchestrator(llm, BuiltinTools.defaultRegistry())
            .handleUserText("который час")
        assertEquals(AgentTurnOutcome.Completed, result.outcome)
        assertTrue(result.toolsUsed.contains(BuiltinTools.GET_CURRENT_TIME))
        assertEquals(0, llm.completionCount)
    }

    @Test
    fun chatWithoutTools_isCompleted() = runBlocking {
        val llm = ScriptedLlm(
            LlmResult.Success(
                LlmResponse(message = ChatMessage(role = "assistant", content = "Привет!")),
            ),
        )
        val result = AgentOrchestrator(llm, BuiltinTools.defaultRegistry())
            .handleUserText("привет")
        assertEquals(AgentTurnOutcome.Completed, result.outcome)
        assertEquals("Привет!", result.assistantText)
        assertTrue(result.toolsUsed.isEmpty())
    }

    @Test
    fun confirmedSuccess_isCompleted() = runBlocking {
        val registry = BuiltinTools.defaultRegistry(
            forgetFact = { ToolResult.Ok("forgot:жена") },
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
                                    name = BuiltinTools.FORGET_FACT,
                                    arguments = """{"query":"жена"}""",
                                ),
                            ),
                        ),
                    ),
                ),
            ),
        )
        val orch = AgentOrchestrator(llm, registry)
        orch.handleUserText("забудь факт про жену")
        val confirmed = orch.handleUserText("подтверждаю")
        assertEquals(AgentTurnOutcome.Completed, confirmed.outcome)
        assertTrue(confirmed.outcome.allowsRecipePersist)
    }

    @Test
    fun unverifiedTelegramSend_isFailed_notCompleted() = runBlocking {
        val registry = BuiltinTools.defaultRegistry(
            sendTelegram = { _, _ ->
                ToolResult.Ok(
                    "Отправка не подтверждена в ленте чата (composer still open).",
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
                                id = "1",
                                function = ToolFunctionCall(
                                    name = BuiltinTools.SEND_TELEGRAM_MESSAGE,
                                    arguments = """{"chat":"мама","text":"привет"}""",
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
                        content = "Сообщение отправлено маме.",
                    ),
                ),
            ),
        )
        val result = AgentOrchestrator(llm, registry).handleUserText("напиши маме в телеграм привет")
        assertEquals(AgentTurnOutcome.Failed, result.outcome)
        assertFalse(result.outcome.marksPlanCompleted)
        assertFalse(result.outcome.allowsRecipePersist)
    }

    @Test
    fun mixedTurn_laterToolError_isNotCompleted() = runBlocking {
        val llm = ScriptedLlm(
            LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        toolCalls = listOf(
                            ToolCall(
                                id = "1",
                                function = ToolFunctionCall(
                                    name = BuiltinTools.GET_CURRENT_TIME,
                                    arguments = "{}",
                                ),
                            ),
                            ToolCall(
                                id = "2",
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
                LlmResponse(
                    message = ChatMessage(
                        role = "assistant",
                        content = "Время узнал, погоду — нет.",
                    ),
                ),
            ),
        )
        val registry = BuiltinTools.defaultRegistry(
            getWeather = { ToolResult.Err("сеть недоступна") },
        )
        val result = AgentOrchestrator(llm, registry).handleUserText("время и погода")
        assertEquals(AgentTurnOutcome.Failed, result.outcome)
        assertFalse(result.outcome.marksPlanCompleted)
    }

    private class ScriptedLlm(
        private vararg val results: LlmResult,
    ) : LlmProvider {
        var completionCount: Int = 0
            private set

        override val id: String = "scripted"

        override suspend fun complete(request: LlmRequest): LlmResult {
            val idx = completionCount
            completionCount++
            return results.getOrElse(idx) {
                LlmResult.Failure("no more scripted responses")
            }
        }
    }
}
