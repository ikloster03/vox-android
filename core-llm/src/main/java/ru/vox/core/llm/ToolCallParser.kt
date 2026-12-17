package ru.vox.core.llm

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.UUID

/**
 * Parses native OpenAI `tool_calls` and a JSON-in-text fallback used by
 * simpler OpenAI-compatible servers (some Ollama / vLLM setups).
 */
object ToolCallParser {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val fencedJsonRegex = Regex(
        pattern = "```(?:json)?\\s*([\\s\\S]*?)```",
        option = RegexOption.IGNORE_CASE,
    )

    fun mergeNativeAndFallback(
        message: ChatMessage,
    ): ChatMessage {
        val native = message.toolCalls.orEmpty()
        if (native.isNotEmpty()) {
            return message.copy(toolCalls = native)
        }
        val content = message.content ?: return message
        val fallback = parseFromText(content)
        return if (fallback.isEmpty()) {
            message
        } else {
            message.copy(
                content = stripToolJson(content),
                toolCalls = fallback,
            )
        }
    }

    fun parseFromText(content: String): List<ToolCall> {
        val candidates = extractJsonCandidates(content)
        for (candidate in candidates) {
            val parsed = runCatching { parseToolPayload(candidate) }.getOrNull()
            if (!parsed.isNullOrEmpty()) return parsed
        }
        return emptyList()
    }

    private fun extractJsonCandidates(content: String): List<String> {
        val results = mutableListOf<String>()
        fencedJsonRegex.findAll(content).forEach { match ->
            results += match.groupValues[1].trim()
        }
        val trimmed = content.trim()
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            results += trimmed
        } else {
            val objectStart = trimmed.indexOf('{')
            val arrayStart = trimmed.indexOf('[')
            val start = when {
                objectStart < 0 -> arrayStart
                arrayStart < 0 -> objectStart
                else -> minOf(objectStart, arrayStart)
            }
            if (start >= 0) {
                results += trimmed.substring(start)
            }
        }
        return results
    }

    private fun parseToolPayload(raw: String): List<ToolCall> {
        val element = json.parseToJsonElement(raw)
        return when (element) {
            is JsonArray -> element.mapNotNull { parseSingleTool(it) }
            is JsonObject -> {
                when {
                    element.containsKey("tool_calls") -> {
                        element["tool_calls"]!!.jsonArray.mapNotNull { parseSingleTool(it) }
                    }
                    element.containsKey("name") || element.containsKey("function") -> {
                        listOfNotNull(parseSingleTool(element))
                    }
                    element.containsKey("tool") -> {
                        listOfNotNull(parseSingleTool(element))
                    }
                    else -> emptyList()
                }
            }
            else -> emptyList()
        }
    }

    private fun parseSingleTool(element: JsonElement): ToolCall? {
        val obj = element as? JsonObject ?: return null
        val id = obj["id"]?.jsonPrimitive?.contentOrNull
            ?: "call_${UUID.randomUUID().toString().take(8)}"

        val functionObj = obj["function"] as? JsonObject
        val name = functionObj?.get("name")?.jsonPrimitive?.contentOrNull
            ?: obj["name"]?.jsonPrimitive?.contentOrNull
            ?: obj["tool"]?.jsonPrimitive?.contentOrNull
            ?: return null

        val argumentsElement = functionObj?.get("arguments")
            ?: obj["arguments"]
            ?: obj["parameters"]
            ?: JsonObject(emptyMap())

        val arguments = when (argumentsElement) {
            is JsonPrimitive -> argumentsElement.content
            else -> argumentsElement.toString()
        }

        return ToolCall(
            id = id,
            type = "function",
            function = ToolFunctionCall(name = name, arguments = arguments),
        )
    }

    private fun stripToolJson(content: String): String {
        var result = content
        fencedJsonRegex.findAll(content).forEach { match ->
            result = result.replace(match.value, "")
        }
        return result.trim().ifEmpty { "" }
    }
}
