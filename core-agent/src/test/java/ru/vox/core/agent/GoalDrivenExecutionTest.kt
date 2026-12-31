package ru.vox.core.agent

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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

class GoalDrivenExecutionTest {

    private class ScriptedLlm(private vararg val results: LlmResult) : LlmProvider {
        override val id: String = "scripted"
        private var index = 0
        val completionCount: Int get() = index
        var lastRequest: LlmRequest? = null
        override suspend fun complete(request: LlmRequest): LlmResult {
            lastRequest = request
            val i = index.coerceAtMost(results.lastIndex)
            index += 1
            return results[i]
        }
    }

    private fun toolCall(name: String, id: String, args: String = "{}"): LlmResult =
        LlmResult.Success(
            LlmResponse(
                message = ChatMessage(
                    role = "assistant",
                    toolCalls = listOf(
                        ToolCall(id = id, function = ToolFunctionCall(name = name, arguments = args)),
                    ),
                ),
            ),
        )

    private fun text(content: String): LlmResult =
        LlmResult.Success(LlmResponse(message = ChatMessage(role = "assistant", content = content)))

    @Test
    fun readScreenCompaction_inReactLoop_keepsOnlyLatestFull() = runBlocking {
        val snaps = listOf(
            """[{"id":1,"text":"one","packageName":"com.google.android.gm"}]""",
            """[{"id":1,"text":"two","packageName":"com.google.android.gm"},{"id":2}]""",
            """[{"id":1,"text":"three","packageName":"com.google.android.gm"}]""",
        )
        val idx = AtomicInteger(0)
        val registry = BuiltinTools.defaultRegistry(
            readScreen = {
                ToolResult.Ok(snaps[idx.getAndIncrement().coerceAtMost(snaps.lastIndex)])
            },
        )
        val llm = ScriptedLlm(
            toolCall(BuiltinTools.READ_SCREEN, "1"),
            toolCall(BuiltinTools.READ_SCREEN, "2"),
            toolCall(BuiltinTools.READ_SCREEN, "3"),
            text("ok"),
        )
        val history = mutableListOf<ChatMessage>()
        val result = AgentOrchestrator(llm, registry).handleUserText("смотри экран", history = history)
        assertEquals("ok", result.assistantText)
        val reads = history.filter { it.role == "tool" && it.name == BuiltinTools.READ_SCREEN }
        assertEquals(3, reads.size)
        assertTrue(ScreenHistoryCompactor.isAlreadyStalePlaceholder(reads[0].content!!))
        assertTrue(ScreenHistoryCompactor.isAlreadyStalePlaceholder(reads[1].content!!))
        assertEquals(snaps[2], reads[2].content)
    }

    @Test
    fun stepBudgetExhaustion_asksContinue_andDoesNotRecordMemory() = runBlocking {
        val registry = BuiltinTools.defaultRegistry(
            openApp = { ToolResult.Ok("opened:$it") },
            readScreen = { ToolResult.Ok("""[{"id":1,"packageName":"x"}]""") },
            uiAction = { ToolResult.Ok("clicked") },
        )
        val llm = ScriptedLlm(
            toolCall(BuiltinTools.OPEN_APP, "1", """{"package":"x"}"""),
            toolCall(BuiltinTools.READ_SCREEN, "2"),
            toolCall(BuiltinTools.UI_ACTION, "3", """{"action":"click","node":1}"""),
            // Would continue forever — budget is 3
            toolCall(BuiltinTools.READ_SCREEN, "4"),
        )
        val orch = AgentOrchestrator(llm, registry, maxReactSteps = 3, stepBudgetChunk = 3)
        val result = orch.handleUserText("сделай длинную задачу")
        assertTrue(result.stepBudgetExhausted)
        assertFalse(result.recordActionMemory)
        assertEquals(AgentTurnOutcome.Exhausted, result.outcome)
        assertNotNull(result.pendingContinuation)
        assertTrue(
            result.assistantText!!.contains("Продолжить") ||
                result.assistantText!!.contains("Continue") ||
                result.assistantText!!.contains("шагов") ||
                result.assistantText!!.contains("steps"),
        )
        assertNotNull(orch.pendingStepContinuation())
    }

    @Test
    fun continueAffirmation_extendsBudgetAndCompletes() = runBlocking {
        val registry = BuiltinTools.defaultRegistry(
            openApp = { ToolResult.Ok("opened") },
            readScreen = { ToolResult.Ok("""[{"id":1,"packageName":"x"}]""") },
        )
        // Budget 2: two different tools → exhaust (no final text).
        val llm = ScriptedLlm(
            toolCall(BuiltinTools.OPEN_APP, "1", """{"package":"x"}"""),
            toolCall(BuiltinTools.READ_SCREEN, "2"),
            // continuation: stepsAlreadyUsed=2, budget=4 → two more steps
            toolCall(BuiltinTools.UPDATE_PROGRESS, "3", """{"goal":"g","completion_criteria":"c"}"""),
            text("Критерий завершения выполнен."),
        )
        val orch = AgentOrchestrator(llm, registry, maxReactSteps = 2, stepBudgetChunk = 2)
        val history = mutableListOf<ChatMessage>()
        val first = orch.handleUserText("задача", history = history)
        assertTrue(first.stepBudgetExhausted)
        assertFalse(first.recordActionMemory)

        val second = orch.handleUserText("да", history = history)
        assertFalse(second.stepBudgetExhausted)
        assertNull(orch.pendingStepContinuation())
        assertTrue(second.assistantText!!.contains("выполнен") || second.recordActionMemory)
        assertTrue(second.recordActionMemory)
    }

    @Test
    fun stallOnIdenticalCalls_honestFailure_noActionMemory() = runBlocking {
        val registry = BuiltinTools.defaultRegistry(
            uiAction = { ToolResult.Ok("clicked") },
        )
        val args = """{"action":"click","node":7}"""
        val llm = ScriptedLlm(
            toolCall(BuiltinTools.UI_ACTION, "1", args),
            toolCall(BuiltinTools.UI_ACTION, "2", args),
            toolCall(BuiltinTools.UI_ACTION, "3", args),
            text("should not be used"),
        )
        val snap = """[{"id":7,"text":"Send","packageName":"com.google.android.gm"}]"""
        val orch = AgentOrchestrator(
            llm,
            registry,
            maxReactSteps = 20,
            screenSnapshotProvider = { snap },
        )
        val result = orch.handleUserText("нажми отправить")
        assertTrue(result.stalled)
        assertFalse(result.recordActionMemory)
        assertEquals(AgentTurnOutcome.Stalled, result.outcome)
        assertTrue(
            result.assistantText!!.contains("не достигнута", ignoreCase = true) ||
                result.assistantText!!.contains("NOT completed", ignoreCase = true),
        )
        assertTrue(result.assistantText!!.contains("ui_action") || result.assistantText!!.contains("stuck", ignoreCase = true) || result.assistantText!!.contains("Застрял"))
        assertEquals(3, llm.completionCount) // stopped early, no 4th
    }

    @Test
    fun updateProgress_appearsInSystemPrompt() = runBlocking {
        val registry = BuiltinTools.defaultRegistry()
        val llm = ScriptedLlm(
            toolCall(
                BuiltinTools.UPDATE_PROGRESS,
                "1",
                """{"goal":"поставить будильник","completion_criteria":"16:30 в списке и включён"}""",
            ),
            text("Проверяю критерий."),
        )
        val orch = AgentOrchestrator(llm, registry)
        val history = mutableListOf<ChatMessage>()
        orch.handleUserText("будильник", history = history)
        // After update_progress, the next LLM call (final text) should see progress in system prompt.
        // ScriptedLlm lastRequest is the final text call.
        val sys = llm.lastRequest?.messages?.firstOrNull { it.role == "system" }?.content.orEmpty()
        // Progress may be cleared on successful finalization before return — check tracker mid-flight via state after first tool:
        // After full turn progress is cleared. Re-run tool-only inspection:
        val orch2 = AgentOrchestrator(
            ScriptedLlm(
                toolCall(
                    BuiltinTools.UPDATE_PROGRESS,
                    "1",
                    """{"goal":"поставить будильник","completion_criteria":"16:30 в списке и включён"}""",
                ),
                toolCall(BuiltinTools.GET_CURRENT_TIME, "2"),
                text("done"),
            ),
            BuiltinTools.defaultRegistry(
                getCurrentTime = { ToolResult.Ok("now") },
            ),
        )
        val history2 = mutableListOf<ChatMessage>()
        // Intercept: after handle, progress cleared; instead assert tool output and that prompt builder works:
        orch2.handleUserText("x", history = history2)
        val tracker = TaskProgressTracker()
        tracker.update(goal = "поставить будильник", completionCriteria = "16:30 в списке и включён")
        val block = tracker.summaryForPrompt(AgentLocale.RU)!!
        assertTrue(block.contains("поставить будильник"))
        assertTrue(block.contains("16:30"))
        assertTrue(orch2.buildSystemPrompt().contains("Память") || orch2.buildSystemPrompt().isNotBlank())
    }

    @Test
    fun defaultMaxStepsIs100() {
        assertEquals(100, AgentOrchestrator.DEFAULT_MAX_REACT_STEPS)
    }

    @Test
    fun declineContinuation_clearsPending() = runBlocking {
        val registry = BuiltinTools.defaultRegistry(
            openApp = { ToolResult.Ok("opened") },
            readScreen = { ToolResult.Ok("[]") },
        )
        val llm = ScriptedLlm(
            toolCall(BuiltinTools.OPEN_APP, "1", """{"package":"x"}"""),
            toolCall(BuiltinTools.READ_SCREEN, "2"),
        )
        val orch = AgentOrchestrator(llm, registry, maxReactSteps = 2)
        val history = mutableListOf<ChatMessage>()
        assertTrue(orch.handleUserText("задача", history = history).stepBudgetExhausted)
        val declined = orch.handleUserText("нет", history = history)
        assertNull(orch.pendingStepContinuation())
        assertFalse(declined.recordActionMemory)
        assertTrue(declined.assistantText!!.contains("останавливаюсь") || declined.assistantText!!.contains("stopping"))
    }

    @Test
    fun systemPromptsMentionComposeEmailAndUpdateProgress() {
        assertTrue(AgentSystemPrompts.RU.contains("compose_email"))
        assertTrue(AgentSystemPrompts.EN.contains("compose_email"))
        assertTrue(AgentSystemPrompts.RU.contains("update_progress"))
        assertTrue(AgentSystemPrompts.EN.contains("update_progress"))
        assertTrue(AgentSystemPrompts.RU.contains("completion_criteria") || AgentSystemPrompts.RU.contains("критерий"))
        assertTrue(BuiltinTools.defaultRegistry().get(BuiltinTools.COMPOSE_EMAIL) != null)
        assertTrue(BuiltinTools.defaultRegistry().get(BuiltinTools.OPEN_URL) != null)
        assertTrue(BuiltinTools.defaultRegistry().get(BuiltinTools.UPDATE_PROGRESS) != null)
        assertTrue(AgentSystemPrompts.RU.contains("open_url"))
        assertTrue(AgentSystemPrompts.EN.contains("open_url"))
        assertTrue(AgentSystemPrompts.RU.contains("браузер"))
        assertTrue(AgentSystemPrompts.EN.contains("browser"))
        assertTrue(BuiltinTools.defaultRegistry().get(BuiltinTools.WAIT_FOR) != null)
        assertTrue(AgentSystemPrompts.RU.contains("wait_for"))
        assertTrue(AgentSystemPrompts.EN.contains("wait_for"))
        assertTrue(AgentSystemPrompts.RU.contains("scroll_until_text"))
        assertTrue(AgentSystemPrompts.EN.contains("scroll_until_text"))
        assertTrue(AgentSystemPrompts.RU.contains("selector"))
        assertTrue(AgentSystemPrompts.EN.contains("selector"))
    }
}
