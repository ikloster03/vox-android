package ru.vox.core.agent

import ru.vox.core.llm.ChatMessage
import ru.vox.core.llm.LlmProvider
import ru.vox.core.llm.LlmRequest
import ru.vox.core.llm.LlmResult

/** Keep the same wire order for every provider, including retries and fallback. */
internal class PlanTurn(private val provider: LlmProvider, private val registry: ToolRegistry) {
    suspend operator fun invoke(history: List<ChatMessage>, onlyTool: String? = null): LlmResult {
        val tools = BuiltinTools.toLlmDefinitions(registry)
        val available = if (onlyTool == null) {
            tools
        } else {
            tools.filter { it.function.name == onlyTool }
        }
        return provider.complete(LlmRequest(messages = history.toList(), tools = available))
    }
}
