package ru.vox.feature.a11y

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * Builds LLM-facing tool payloads that embed a settled screen + delivery verdict
 * while keeping a short human [message] for speech/UI fallbacks.
 */
object PostActionScreenPayload {
    private val json = Json { ignoreUnknownKeys = true }

    const val SCREEN_KEY = "screen"
    const val OUTCOME_KEY = "outcome"
    const val WINDOW_CHANGED_KEY = "window_changed"
    const val APP_CHANGED_KEY = "app_changed"

    /** Marker used by [ScreenHistoryCompactor] when rewriting embedded screens. */
    const val STALE_SCREEN_MARKER = "[stale screen snapshot:"

    fun format(
        message: String,
        outcome: DeliveryOutcome,
        windowChanged: Boolean,
        appChanged: Boolean,
        screenJson: String? = null,
        extra: Map<String, JsonElement> = emptyMap(),
    ): String {
        val obj = buildJsonObject {
            put("message", message)
            put(OUTCOME_KEY, outcome.wireValue())
            put(WINDOW_CHANGED_KEY, windowChanged)
            put(APP_CHANGED_KEY, appChanged)
            for ((k, v) in extra) {
                put(k, v)
            }
            if (!screenJson.isNullOrBlank()) {
                put(SCREEN_KEY, parseScreenElement(screenJson))
            }
        }
        return json.encodeToString(JsonObject.serializer(), obj)
    }

    fun formatWaitFor(
        matched: Boolean,
        elapsedMs: Long,
        packageName: String?,
        matchedNodeId: Int?,
        screenJson: String,
        aborted: Boolean = false,
    ): String {
        val obj = buildJsonObject {
            put("matched", matched)
            put("elapsed_ms", elapsedMs)
            put("package_name", packageName ?: "")
            if (matchedNodeId != null) put("matched_node_id", matchedNodeId)
            if (aborted) put("aborted", true)
            put(SCREEN_KEY, parseScreenElement(screenJson))
        }
        return json.encodeToString(JsonObject.serializer(), obj)
    }

    fun formatScrollUntil(
        message: String,
        outcome: DeliveryOutcome,
        matched: Boolean,
        scrollsPerformed: Int,
        matchedNodeId: Int?,
        windowChanged: Boolean,
        appChanged: Boolean,
        screenJson: String?,
        aborted: Boolean = false,
        endOfList: Boolean = false,
    ): String {
        val extra = buildMap {
            put("matched", JsonPrimitive(matched))
            put("scrolls_performed", JsonPrimitive(scrollsPerformed))
            if (matchedNodeId != null) put("matched_node_id", JsonPrimitive(matchedNodeId))
            if (aborted) put("aborted", JsonPrimitive(true))
            if (endOfList) put("end_of_list", JsonPrimitive(true))
        }
        return format(
            message = message,
            outcome = outcome,
            windowChanged = windowChanged,
            appChanged = appChanged,
            screenJson = screenJson,
            extra = extra,
        )
    }

    fun parseScreenElement(screenJson: String): JsonElement {
        val trimmed = screenJson.trim()
        if (trimmed.isEmpty()) return JsonArray(emptyList())
        return runCatching { json.parseToJsonElement(trimmed) }.getOrElse {
            JsonPrimitive(trimmed)
        }
    }

    /**
     * Extracts the raw screen JSON fragment from a tool payload, if present.
     * Supports structured JSON (`"screen": …`) and legacy `screen_snapshot=` blocks.
     */
    fun extractEmbeddedScreen(toolContent: String): String? {
        val trimmed = toolContent.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith(STALE_SCREEN_MARKER) ||
            trimmed.startsWith("[stale screen snapshot:")
        ) {
            return null
        }
        // Full read_screen payloads are bare arrays.
        if (trimmed.startsWith("[")) return trimmed
        runCatching {
            val element = json.parseToJsonElement(trimmed)
            val obj = element as? JsonObject ?: return@runCatching null
            val screen = obj[SCREEN_KEY] ?: return@runCatching null
            when (screen) {
                is JsonNull -> null
                is JsonPrimitive -> screen.content.takeIf { it.isNotBlank() }
                else -> json.encodeToString(JsonElement.serializer(), screen)
            }
        }.getOrNull()?.let { return it }

        val legacy = Regex("""screen_snapshot=\s*\n(\[.*])""", RegexOption.DOT_MATCHES_ALL)
            .find(trimmed)?.groupValues?.getOrNull(1)
        return legacy?.trim()
    }

    /**
     * Replaces an embedded screen in a JSON tool payload with a stale placeholder string,
     * preserving other fields. Falls back to a whole-content placeholder when not JSON.
     */
    fun replaceEmbeddedScreenWithStale(
        toolContent: String,
        stalePlaceholder: String,
    ): String {
        val trimmed = toolContent.trim()
        if (trimmed.isEmpty()) return stalePlaceholder
        if (trimmed.startsWith("[")) {
            return stalePlaceholder
        }
        val parsed = runCatching {
            json.parseToJsonElement(trimmed) as? JsonObject
        }.getOrNull() ?: return stalePlaceholder

        if (!parsed.containsKey(SCREEN_KEY)) {
            // Legacy screen_snapshot= block
            if (trimmed.contains("screen_snapshot=")) {
                return trimmed.replace(
                    Regex("""screen_snapshot=\s*\n\[.*]""", RegexOption.DOT_MATCHES_ALL),
                    "screen_snapshot=\n$stalePlaceholder",
                )
            }
            return toolContent
        }

        val rebuilt = JsonObject(
            parsed.toMutableMap().apply {
                put(SCREEN_KEY, JsonPrimitive(stalePlaceholder))
            },
        )
        return json.encodeToString(JsonObject.serializer(), rebuilt)
    }

    fun hasEmbeddedScreen(toolContent: String): Boolean =
        extractEmbeddedScreen(toolContent) != null
}
