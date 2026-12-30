package ru.vox.core.agent

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import ru.vox.core.llm.ChatMessage

/**
 * Keeps only the latest screen snapshot verbatim in history (from `read_screen` or
 * embedded `screen` in navigation tools); older snapshots become one-line stale
 * placeholders so long ReAct turns stay compact.
 */
object ScreenHistoryCompactor {
    private val json = Json { ignoreUnknownKeys = true }

    private val SCREEN_BEARING_TOOLS = setOf(
        BuiltinTools.READ_SCREEN,
        BuiltinTools.UI_ACTION,
        BuiltinTools.WAIT_FOR,
        BuiltinTools.OPEN_APP,
        BuiltinTools.OPEN_URL,
    )

    fun compactStaleReadScreens(history: MutableList<ChatMessage>) {
        compactStaleScreens(history)
    }

    fun compactStaleScreens(history: MutableList<ChatMessage>) {
        val indices = history.indices.filter { i ->
            val msg = history[i]
            msg.role == "tool" &&
                msg.name in SCREEN_BEARING_TOOLS &&
                hasCompactableScreen(msg.content.orEmpty(), msg.name)
        }
        if (indices.size <= 1) return
        for (i in indices.dropLast(1)) {
            val content = history[i].content.orEmpty()
            if (isAlreadyStalePlaceholder(content)) continue
            val name = history[i].name
            history[i] = history[i].copy(
                content = compactToolContent(content, name),
            )
        }
    }

    fun compactToolContent(content: String, toolName: String?): String {
        if (isAlreadyStalePlaceholder(content)) return content
        val snapshot = extractScreenPayload(content, toolName) ?: return content
        val placeholder = stalePlaceholder(snapshot)
        return when (toolName) {
            BuiltinTools.READ_SCREEN -> placeholder
            else -> replaceEmbeddedScreen(content, placeholder)
        }
    }

    fun hasCompactableScreen(content: String, toolName: String?): Boolean {
        if (content.isBlank()) return false
        if (isAlreadyStalePlaceholder(content)) return false
        return extractScreenPayload(content, toolName) != null
    }

    fun extractScreenPayload(content: String, toolName: String?): String? {
        val trimmed = content.trim()
        if (trimmed.isEmpty() || isAlreadyStalePlaceholder(trimmed)) return null
        if (toolName == BuiltinTools.READ_SCREEN) {
            return trimmed.takeIf { it.startsWith("[") || it.startsWith("{") || it.isNotBlank() }
        }
        // Bare array (defensive).
        if (trimmed.startsWith("[")) return trimmed
        runCatching {
            val obj = json.parseToJsonElement(trimmed).jsonObject
            val screen = obj["screen"] ?: return@runCatching null
            when (screen) {
                is JsonNull -> null
                is JsonPrimitive -> {
                    val raw = screen.content
                    if (isAlreadyStalePlaceholder(raw)) null else raw
                }
                else -> json.encodeToString(JsonElement.serializer(), screen)
            }
        }.getOrNull()?.let { return it }

        val legacy = Regex("""screen_snapshot=\s*\n(\[.*])""", RegexOption.DOT_MATCHES_ALL)
            .find(trimmed)?.groupValues?.getOrNull(1)
        return legacy?.trim()
    }

    fun replaceEmbeddedScreen(toolContent: String, stalePlaceholder: String): String {
        val trimmed = toolContent.trim()
        if (trimmed.startsWith("[")) return stalePlaceholder
        val parsed = runCatching {
            json.parseToJsonElement(trimmed) as? JsonObject
        }.getOrNull()
        if (parsed != null && parsed.containsKey("screen")) {
            val rebuilt = JsonObject(
                parsed.toMutableMap().apply {
                    put("screen", JsonPrimitive(stalePlaceholder))
                },
            )
            return json.encodeToString(JsonObject.serializer(), rebuilt)
        }
        if (trimmed.contains("screen_snapshot=")) {
            return trimmed.replace(
                Regex("""screen_snapshot=\s*\n\[.*]""", RegexOption.DOT_MATCHES_ALL),
                "screen_snapshot=\n$stalePlaceholder",
            )
        }
        return stalePlaceholder(toolContent)
    }

    fun stalePlaceholder(snapshotOrAny: String): String {
        val pkg = extractPackage(snapshotOrAny) ?: "?"
        val nodes = estimateNodeCount(snapshotOrAny)
        return "[stale screen snapshot: $pkg, $nodes nodes — replaced by newer snapshot]"
    }

    fun isAlreadyStalePlaceholder(content: String): Boolean =
        content.trimStart().startsWith("[stale screen snapshot:")

    fun extractPackage(snapshot: String): String? {
        val pkgField = Regex(""""packageName"\s*:\s*"([^"]+)"""")
            .find(snapshot)?.groupValues?.getOrNull(1)
        if (!pkgField.isNullOrBlank()) return pkgField
        val pkgNameField = Regex(""""package_name"\s*:\s*"([^"]+)"""")
            .find(snapshot)?.groupValues?.getOrNull(1)
        if (!pkgNameField.isNullOrBlank()) return pkgNameField
        // Some dumps may only mention package in free text.
        return Regex("""\b([a-zA-Z0-9_]+(?:\.[a-zA-Z0-9_]+)+)\b""")
            .find(snapshot)?.groupValues?.getOrNull(1)
    }

    fun estimateNodeCount(snapshot: String): Int {
        val idMatches = Regex(""""id"\s*:""").findAll(snapshot).count()
        if (idMatches > 0) return idMatches
        val trimmed = snapshot.trim()
        if (trimmed == "[]" || trimmed.isBlank()) return 0
        return 1
    }
}
