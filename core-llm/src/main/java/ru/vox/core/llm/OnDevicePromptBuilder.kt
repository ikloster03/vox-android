package ru.vox.core.llm

/**
 * Builds a compact chat prompt for small on-device models that lack native
 * OpenAI function-calling. Tools are described inline; the model must emit
 * `<tool_call>…</tool_call>` tags when invoking them.
 */
object OnDevicePromptBuilder {

    val TOOL_CALL_INSTRUCTION: String =
        "When you need a device action, reply ONLY with one or more tags:\n" +
            "<tool_call>{\"name\":\"TOOL_NAME\",\"arguments\":{...}}</tool_call>\n" +
            "Do not invent tool names. For ordinary answers, reply with plain text (no fake tool narration)."

    fun buildPrompt(
        messages: List<ChatMessage>,
        tools: List<ToolDefinition>,
        localeTag: String = "ru",
    ): String = buildString {
        appendLine(systemPreamble(localeTag))
        if (tools.isNotEmpty()) {
            appendLine()
            appendLine("Available tools:")
            tools.forEach { tool ->
                val fn = tool.function
                append("- ")
                append(fn.name)
                append(": ")
                append(fn.description.trim().replace('\n', ' '))
                append(" params=")
                append(fn.parameters.toString())
                appendLine()
            }
            appendLine()
            appendLine(TOOL_CALL_INSTRUCTION)
        }
        appendLine()
        appendLine("Conversation:")
        messages.forEach { message ->
            val role = when (message.role.lowercase()) {
                "system" -> "System"
                "assistant" -> "Assistant"
                "tool" -> "Tool"
                else -> "User"
            }
            val body = when {
                !message.toolCalls.isNullOrEmpty() -> {
                    message.toolCalls.joinToString("\n") { call ->
                        """<tool_call>{"name":"${call.function.name}","arguments":${call.function.arguments.ifBlank { "{}" }}}</tool_call>"""
                    }
                }
                message.role.equals("tool", ignoreCase = true) -> {
                    "result(${message.name ?: message.toolCallId ?: "?"}): ${message.content.orEmpty()}"
                }
                else -> message.content.orEmpty()
            }
            if (body.isNotBlank()) {
                append(role)
                append(": ")
                appendLine(body.trim())
            }
        }
        append("Assistant:")
    }

    private fun systemPreamble(localeTag: String): String {
        val isRu = localeTag.lowercase().startsWith("ru")
        return if (isRu) {
            "Ты — голосовой ассистент Vox на устройстве. Отвечай кратко на языке пользователя. " +
                "Не утверждай, что действие выполнено, пока нет результата инструмента."
        } else {
            "You are the on-device Vox voice assistant. Reply briefly in the user's language. " +
                "Never claim a device action succeeded without a tool result."
        }
    }
}
