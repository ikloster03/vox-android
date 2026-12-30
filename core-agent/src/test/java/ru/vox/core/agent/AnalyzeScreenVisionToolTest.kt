package ru.vox.core.agent

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.core.llm.ChatMessage
import ru.vox.core.llm.LlmProvider
import ru.vox.core.llm.LlmRequest
import ru.vox.core.llm.LlmResponse
import ru.vox.core.llm.LlmResult
import ru.vox.core.llm.ToolCall
import ru.vox.core.llm.ToolFunctionCall

class AnalyzeScreenVisionToolTest {

    @Test
    fun registry_exposes_analyze_screen_vision() {
        val registry = BuiltinTools.defaultRegistry()
        assertTrue(registry.get(BuiltinTools.ANALYZE_SCREEN_VISION) != null)
    }

    @Test
    fun tool_result_never_contains_base64_in_history() = runBlocking {
        val hugeB64 = "A".repeat(900)
        val registry = BuiltinTools.defaultRegistry(
            analyzeScreenVision = { _, _ ->
                ToolResult.Ok("data:image/jpeg;base64,$hugeB64 should not leak; labels: Buy@(10,20)")
            },
            readScreen = { ToolResult.Ok("[]") },
        )
        val llm = ScriptedLlm(
            toolThenText(
                toolName = BuiltinTools.ANALYZE_SCREEN_VISION,
                args = """{"question":"где кнопка?"}""",
                finalText = "Кнопка Buy примерно (10,20)",
            ),
        )
        val history = mutableListOf<ChatMessage>()
        val result = AgentOrchestrator(
            llm = llm,
            registry = registry,
            visionFallbackEnabledProvider = { true },
        ).handleUserText(
            userText = "осмотри экран визуально",
            screenJson = "[]",
            history = history,
        )
        assertEquals("Кнопка Buy примерно (10,20)", result.assistantText)
        val toolMsgs = history.filter { it.role == "tool" && it.name == BuiltinTools.ANALYZE_SCREEN_VISION }
        assertTrue(toolMsgs.isNotEmpty())
        for (msg in toolMsgs) {
            val content = msg.content.orEmpty()
            assertFalse(content.contains("data:image"))
            assertFalse(content.contains(hugeB64.take(80)))
        }
    }

    @Test
    fun prompts_mention_vision_fallback_rules() {
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("analyze_screen_vision"))
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("VISION-ФОЛЛБЭК"))
        assertTrue(AgentSystemPrompts.EN.contains("analyze_screen_vision"))
        assertTrue(AgentSystemPrompts.EN.contains("VISION FALLBACK"))
        assertTrue(AgentSystemPrompts.EN.contains("read_screen FIRST"))
    }

    @Test
    fun stall_finalizer_appends_vision_hint() {
        val stall = StallDetector.Stall(
            reason = StallDetector.StallReason.UI_NO_SCREEN_CHANGE,
            stuckOn = "ui_action({\"action\":\"click\"})",
            likelyCause = "empty accessibility tree",
            consecutiveCount = 4,
        )
        val text = StallFinalizer.format(
            locale = AgentLocale.RU,
            stall = stall,
            goal = "заказ",
            completionCriteria = "кнопка нажата",
            visionEnabled = true,
            visionUsedThisTurn = false,
        )
        assertTrue(text.contains("Vision-фоллбэк") || text.contains("analyze_screen_vision"))
    }

    private fun toolThenText(
        toolName: String,
        args: String,
        finalText: String,
    ): List<LlmResult> = listOf(
        LlmResult.Success(
            LlmResponse(
                message = ChatMessage(
                    role = "assistant",
                    content = null,
                    toolCalls = listOf(
                        ToolCall(
                            id = "call_vision",
                            function = ToolFunctionCall(name = toolName, arguments = args),
                        ),
                    ),
                ),
                finishReason = "tool_calls",
            ),
        ),
        LlmResult.Success(
            LlmResponse(
                message = ChatMessage(role = "assistant", content = finalText),
                finishReason = "stop",
            ),
        ),
    )

    private class ScriptedLlm(private val results: List<LlmResult>) : LlmProvider {
        constructor(vararg results: LlmResult) : this(results.toList())

        private var index = 0
        override val id: String = "scripted"
        override suspend fun complete(request: LlmRequest): LlmResult {
            if (index >= results.size) {
                return LlmResult.Success(
                    LlmResponse(message = ChatMessage(role = "assistant", content = "done")),
                )
            }
            return results[index++]
        }
    }
}
