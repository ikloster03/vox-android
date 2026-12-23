package ru.vox.core.llm

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.UUID

/**
 * Parses on-device model replies that use the compact
 * `<tool_call>{"name":"...","arguments":{...}}</tool_call>` format
 * (and a few JSON-block fallbacks) into standard [ToolCall] values.
 */
object OnDeviceToolCallParser {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = false
    }

    private val toolCallTagRegex = Regex(
        pattern = """<tool_call>\s*([\s\S]*?)\s*</tool_call>""",
        option = RegexOption.IGNORE_CASE,
    )

    private val fencedJsonRegex = Regex(
        pattern = "```(?:json)?\\s*([\\s\\S]*?)```",
        option = RegexOption.IGNORE_CASE,
    )

    data class ParseResult(
        val toolCalls: List<ToolCall>,
        val remainingText: String,
    )

    fun parse(content: String): ParseResult {
        if (content.isBlank()) {
            return ParseResult(emptyList(), "")
        }

        val tagMatches = toolCallTagRegex.findAll(content).toList()
        if (tagMatches.isNotEmpty()) {
            val fromTags = mutableListOf<ToolCall>()
            var stripped = content
            tagMatches.forEach { match ->
                val payload = match.groupValues[1].trim()
                parseSinglePayload(payload)?.let { fromTags += it }
                stripped = stripped.replace(match.value, "")
            }
            return ParseResult(
                toolCalls = fromTags,
                remainingText = stripped.trim(),
            )
        }

        // Fallback: reuse OpenAI-style JSON-in-text heuristics for models that
        // ignore the <tool_call> wrapper but still emit JSON tool objects.
        val fallback = ToolCallParser.parseFromText(content)
        if (fallback.isNotEmpty()) {
            var text = content
            fencedJsonRegex.findAll(content).forEach { match ->
                text = text.replace(match.value, "")
            }
            return ParseResult(
                toolCalls = fallback,
                remainingText = text.trim(),
            )
        }

        return ParseResult(toolCalls = emptyList(), remainingText = content.trim())
    }

    private fun parseSinglePayload(raw: String): ToolCall? {
        if (raw.isBlank()) return null
        return runCatching {
            val element = json.parseToJsonElement(raw)
            parseToolElement(element)
        }.getOrNull()
    }

    private fun parseToolElement(element: JsonElement): ToolCall? {
        return when (element) {
            is JsonObject -> parseToolObject(element)
            is JsonArray -> element.firstNotNullOfOrNull { child ->
                (child as? JsonObject)?.let { parseToolObject(it) }
            }
            else -> null
        }
    }

    private fun parseToolObject(obj: JsonObject): ToolCall? {
        val functionObj = obj["function"] as? JsonObject
        val name = functionObj?.get("name")?.jsonPrimitive?.contentOrNull
            ?: obj["name"]?.jsonPrimitive?.contentOrNull
            ?: obj["tool"]?.jsonPrimitive?.contentOrNull
            ?: return null
        if (name.isBlank()) return null

        val argumentsElement = functionObj?.get("arguments")
            ?: obj["arguments"]
            ?: obj["parameters"]
            ?: JsonObject(emptyMap())

        val arguments = when (argumentsElement) {
            is JsonObject, is JsonArray -> argumentsElement.toString()
            is JsonPrimitive -> {
                val rawArgs = argumentsElement.content
                // Reject non-JSON argument strings (e.g. bare tokens from broken payloads).
                if (rawArgs.isBlank()) {
                    "{}"
                } else if (rawArgs.trimStart().startsWith("{") || rawArgs.trimStart().startsWith("[")) {
                    rawArgs
                } else {
                    return null
                }
            }
            else -> return null
        }

        val id = obj["id"]?.jsonPrimitive?.contentOrNull
            ?: "call_${UUID.randomUUID().toString().take(8)}"

        return ToolCall(
            id = id,
            type = "function",
            function = ToolFunctionCall(name = name, arguments = arguments),
        )
    }
}
