package ru.vox.core.agent

import ru.vox.core.debug.VoxDebugLog
import ru.vox.core.llm.ChatMessage
import ru.vox.core.llm.LlmProvider
import ru.vox.core.llm.LlmRequest
import ru.vox.core.llm.LlmResult
import ru.vox.core.llm.ToolCall

/**
 * Minimal agent loop: LLM → tool calls → confirmation → execution.
 */
class AgentOrchestrator(
    private val llm: LlmProvider,
    private val registry: ToolRegistry = BuiltinTools.defaultRegistry(),
    private val confirmationGuard: ConfirmationGuard = ConfirmationGuard(),
    private val systemPrompt: String = DEFAULT_SYSTEM_PROMPT,
) {
    data class TurnResult(
        val assistantText: String?,
        val toolOutputs: List<String> = emptyList(),
        val awaitingConfirmation: Boolean = false,
        val confirmationSummary: String? = null,
        val error: String? = null,
    )

    suspend fun handleUserText(
        userText: String,
        screenJson: String? = null,
        history: MutableList<ChatMessage> = mutableListOf(),
    ): TurnResult {
        // If a sensitive tool is pending, treat utterance as confirmation/cancel.
        confirmationGuard.pending?.let { pending ->
            return when (confirmationGuard.onUserUtterance(userText)) {
                ConfirmationGuard.Decision.ALLOW -> {
                    val action = confirmationGuard.consumePending() ?: pending
                    val tool = registry.get(action.toolName)
                        ?: return TurnResult(assistantText = null, error = "Неизвестный инструмент")
                    val result = tool.execute(
                        action.arguments,
                        ToolContext(screenJson = screenJson),
                    )
                    TurnResult(
                        assistantText = when (result) {
                            is ToolResult.Ok -> "Готово: ${result.output}"
                            is ToolResult.Err -> "Ошибка: ${result.message}"
                            is ToolResult.NeedsConfirmation -> result.summary
                        },
                        toolOutputs = listOf(result.toLog()),
                    )
                }
                ConfirmationGuard.Decision.DENY -> TurnResult(
                    assistantText = "Отменено.",
                )
                ConfirmationGuard.Decision.AWAIT_CONFIRMATION -> TurnResult(
                    assistantText = "Скажите «да» для подтверждения или «отмена».",
                    awaitingConfirmation = true,
                    confirmationSummary = pending.summary,
                )
            }
        }

        if (history.none { it.role == "system" }) {
            history.add(0, ChatMessage(role = "system", content = systemPrompt))
        }
        history.add(ChatMessage(role = "user", content = userText))
        VoxDebugLog.i(TAG, "handleUserText len=${userText.length} llm=${llm.id}")

        val llmResult = llm.complete(
            LlmRequest(
                messages = history.toList(),
                tools = BuiltinTools.toLlmDefinitions(registry),
            ),
        )

        return when (llmResult) {
            is LlmResult.Failure -> {
                VoxDebugLog.e(TAG, "llm failure: ${llmResult.message}")
                TurnResult(
                    assistantText = null,
                    error = llmResult.message,
                )
            }
            is LlmResult.Success -> {
                val message = llmResult.response.message
                history.add(message)
                val toolCalls = message.toolCalls.orEmpty()
                if (toolCalls.isEmpty()) {
                    TurnResult(assistantText = message.content)
                } else {
                    VoxDebugLog.i(TAG, "toolCalls=${toolCalls.map { it.function.name }}")
                    executeToolCalls(toolCalls, screenJson, history)
                }
            }
        }
    }

    private suspend fun executeToolCalls(
        toolCalls: List<ToolCall>,
        screenJson: String?,
        history: MutableList<ChatMessage>,
    ): TurnResult {
        val outputs = mutableListOf<String>()
        var assistantText: String? = null

        for (call in toolCalls) {
            val tool = registry.get(call.function.name)
            if (tool == null) {
                outputs += "Unknown tool: ${call.function.name}"
                continue
            }

            val summary = "${tool.name}(${call.function.arguments})"
            when (confirmationGuard.beforeExecute(tool, call.function.arguments, summary)) {
                ConfirmationGuard.Decision.AWAIT_CONFIRMATION -> {
                    return TurnResult(
                        assistantText = "Подтвердите действие: $summary. Скажите «да» или «отмена».",
                        toolOutputs = outputs,
                        awaitingConfirmation = true,
                        confirmationSummary = summary,
                    )
                }
                ConfirmationGuard.Decision.DENY -> {
                    outputs += "Denied: $summary"
                    continue
                }
                ConfirmationGuard.Decision.ALLOW -> {
                    val result = tool.execute(
                        call.function.arguments,
                        ToolContext(screenJson = screenJson),
                    )
                    val logged = result.toLog()
                    VoxDebugLog.i(TAG, "tool ${tool.name} → $logged")
                    outputs += logged
                    history.add(
                        ChatMessage(
                            role = "tool",
                            toolCallId = call.id,
                            name = tool.name,
                            content = logged,
                        ),
                    )
                    assistantText = when (result) {
                        is ToolResult.Ok -> result.output
                        is ToolResult.Err -> result.message
                        is ToolResult.NeedsConfirmation -> result.summary
                    }
                }
            }
        }

        return TurnResult(
            assistantText = assistantText,
            toolOutputs = outputs,
        )
    }

    private fun ToolResult.toLog(): String = when (this) {
        is ToolResult.Ok -> output
        is ToolResult.Err -> "error: $message"
        is ToolResult.NeedsConfirmation -> "needs_confirmation: $summary"
    }

    companion object {
        private const val TAG = "Agent"

        const val DEFAULT_SYSTEM_PROMPT =
            "Ты голосовой ассистент доступности Vox для слепых пользователей Android. " +
                "Работай вместе с TalkBack. Отвечай кратко по-русски. " +
                "Используй инструменты для действий на устройстве. " +
                "Чувствительные действия (сообщения, звонки, платежи) требуют подтверждения."
    }
}
