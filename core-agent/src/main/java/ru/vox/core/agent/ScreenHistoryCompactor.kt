package ru.vox.core.agent

import ru.vox.core.llm.ChatMessage

/**
 * Keeps only the latest [BuiltinTools.READ_SCREEN] tool payload verbatim in history;
 * older snapshots become one-line stale placeholders so long ReAct turns stay compact.
 */
object ScreenHistoryCompactor {
    fun compactStaleReadScreens(history: MutableList<ChatMessage>) {
        val readIndices = history.indices.filter { i ->
            val msg = history[i]
            msg.role == "tool" && msg.name == BuiltinTools.READ_SCREEN
        }
        if (readIndices.size <= 1) return
        val latest = readIndices.last()
        for (i in readIndices.dropLast(1)) {
            val content = history[i].content.orEmpty()
            if (isAlreadyStalePlaceholder(content)) continue
            history[i] = history[i].copy(content = stalePlaceholder(content))
        }
        // Ensure latest is not accidentally a placeholder from a prior compaction bug.
        val latestContent = history[latest].content.orEmpty()
        if (isAlreadyStalePlaceholder(latestContent) && latestContent.isNotBlank()) {
            // leave as-is — caller just wrote a real snapshot
        }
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
