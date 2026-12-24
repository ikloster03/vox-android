package ru.vox.core.data.notes

/**
 * Pure Kotlin helpers for splitting note bodies into paragraphs/sentences and
 * applying surgical voice edits. Paragraph indices are **1-based**.
 */
object NoteFragmentHelper {

    fun paragraphs(content: String): List<NoteParagraph> {
        if (content.isEmpty()) return emptyList()
        val normalized = content.replace("\r\n", "\n").replace('\r', '\n')
        val delim = if (normalized.contains("\n\n")) {
            Regex("\n\\s*\n")
        } else {
            Regex("\n")
        }
        val parts = normalized.split(delim).map { it.trimEnd('\n') }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return emptyList()
        return buildParagraphsFromParts(normalized, parts)
    }

    private fun buildParagraphsFromParts(full: String, parts: List<String>): List<NoteParagraph> {
        val out = mutableListOf<NoteParagraph>()
        var searchFrom = 0
        var index = 1
        for (raw in parts) {
            val start = full.indexOf(raw, searchFrom).takeIf { it >= 0 } ?: searchFrom
            val end = start + raw.length
            out += NoteParagraph(index = index, text = raw, startOffset = start, endOffset = end)
            index++
            searchFrom = end
        }
        return out
    }

    fun sentences(paragraphText: String): List<String> {
        val trimmed = paragraphText.trim()
        if (trimmed.isEmpty()) return emptyList()
        val regex = Regex("""(?<=[.!?…])\s+""")
        return trimmed.split(regex).map { it.trim() }.filter { it.isNotEmpty() }
    }

    fun paragraphCount(content: String): Int = paragraphs(content).size

    fun readParagraph(content: String, index: Int): NoteParagraph? {
        val paras = paragraphs(content)
        return paras.firstOrNull { it.index == index }
    }

    fun readRange(content: String, startIndex: Int, endIndex: Int): String {
        val paras = paragraphs(content)
        if (paras.isEmpty()) return ""
        val from = startIndex.coerceAtLeast(1)
        val to = endIndex.coerceAtLeast(from)
        return paras.filter { it.index in from..to }.joinToString("\n\n") { it.text }
    }

    fun readAtCursor(content: String, paragraphIndex: Int): NoteParagraph? {
        val paras = paragraphs(content)
        if (paras.isEmpty()) return null
        val clamped = paragraphIndex.coerceIn(1, paras.size)
        return paras.first { it.index == clamped }
    }

    fun nextIndex(content: String, current: Int): Int {
        val count = paragraphCount(content)
        if (count == 0) return 1
        return (current + 1).coerceAtMost(count)
    }

    fun prevIndex(content: String, current: Int): Int {
        val count = paragraphCount(content)
        if (count == 0) return 1
        return (current - 1).coerceAtLeast(1)
    }

    fun findParagraphIndex(content: String, query: String): Int? {
        val q = query.trim()
        if (q.isEmpty()) return null
        return paragraphs(content).firstOrNull { it.text.contains(q, ignoreCase = true) }?.index
    }

    fun searchInContent(
        content: String,
        query: String,
        noteId: Long? = null,
        noteTitle: String? = null,
    ): List<NoteSearchMatch> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val out = mutableListOf<NoteSearchMatch>()
        for (para in paragraphs(content)) {
            var from = 0
            val lower = para.text.lowercase()
            val needle = q.lowercase()
            while (true) {
                val at = lower.indexOf(needle, from)
                if (at < 0) break
                val absStart = para.startOffset + at
                val absEnd = absStart + q.length
                val snippet = snippetAround(para.text, at, q.length)
                out += NoteSearchMatch(
                    noteId = noteId,
                    noteTitle = noteTitle,
                    paragraphIndex = para.index,
                    startOffset = absStart,
                    endOffset = absEnd,
                    snippet = snippet,
                )
                from = at + needle.length.coerceAtLeast(1)
            }
        }
        return out
    }

    private fun snippetAround(text: String, matchAt: Int, matchLen: Int, radius: Int = 40): String {
        val start = (matchAt - radius).coerceAtLeast(0)
        val end = (matchAt + matchLen + radius).coerceAtMost(text.length)
        val prefix = if (start > 0) "…" else ""
        val suffix = if (end < text.length) "…" else ""
        return prefix + text.substring(start, end).trim() + suffix
    }

    fun append(content: String, text: String): String {
        val addition = text.trimEnd()
        if (addition.isEmpty()) return content
        return when {
            content.isEmpty() -> addition
            content.endsWith("\n\n") -> content + addition
            content.endsWith("\n") -> content + "\n" + addition
            else -> content + "\n\n" + addition
        }
    }

    fun prepend(content: String, text: String): String {
        val addition = text.trimEnd()
        if (addition.isEmpty()) return content
        return when {
            content.isEmpty() -> addition
            else -> addition + "\n\n" + content
        }
    }

    fun insertAfterParagraph(content: String, paragraphIndex: Int, text: String): String {
        val paras = paragraphs(content).toMutableList()
        if (paras.isEmpty()) return text.trimEnd()
        val idx = paragraphIndex.coerceIn(1, paras.size)
        val insertAt = paras.indexOfFirst { it.index == idx }
        val addition = text.trimEnd()
        if (addition.isEmpty()) return content
        paras.add(insertAt + 1, NoteParagraph(0, addition, 0, 0))
        return paras.joinToString("\n\n") { it.text }
    }

    /**
     * Inserts [text] as a new paragraph at the cursor position
     * (before the paragraph at [paragraphIndex], or at start when index ≤ 1).
     */
    fun insertAtCursor(content: String, paragraphIndex: Int, text: String): String {
        val addition = text.trimEnd()
        if (addition.isEmpty()) return content
        val paras = paragraphs(content).toMutableList()
        if (paras.isEmpty()) return addition
        val targetIndex = paragraphIndex.coerceIn(1, paras.size)
        val at = paras.indexOfFirst { it.index == targetIndex }.coerceAtLeast(0)
        paras.add(at, NoteParagraph(0, addition, 0, 0))
        return paras.joinToString("\n\n") { it.text }
    }

    fun replaceParagraph(content: String, paragraphIndex: Int, text: String): String {
        val paras = paragraphs(content)
        if (paras.isEmpty()) return text.trimEnd()
        val target = paras.firstOrNull { it.index == paragraphIndex } ?: return content
        val replacement = text.trimEnd()
        return content.substring(0, target.startOffset) +
            replacement +
            content.substring(target.endOffset)
    }

    fun replaceFragment(content: String, targetFragment: String, replacement: String): String {
        val target = targetFragment
        if (target.isEmpty()) return content
        val at = content.indexOf(target, ignoreCase = false)
        if (at < 0) {
            val atIgnore = content.indexOf(target, ignoreCase = true)
            if (atIgnore < 0) return content
            return content.substring(0, atIgnore) + replacement +
                content.substring(atIgnore + target.length)
        }
        return content.substring(0, at) + replacement + content.substring(at + target.length)
    }

    fun deleteParagraph(content: String, paragraphIndex: Int): String {
        val paras = paragraphs(content)
        if (paras.isEmpty()) return content
        return paras.filter { it.index != paragraphIndex }.joinToString("\n\n") { it.text }
    }

    fun insertAfterPhrase(content: String, phrase: String, text: String): String {
        val needle = phrase.trim()
        if (needle.isEmpty()) return append(content, text)
        val at = content.indexOf(needle, ignoreCase = true)
        if (at < 0) return append(content, text)
        val insertPos = at + needle.length
        val addition = text.trimEnd()
        if (addition.isEmpty()) return content
        return content.substring(0, insertPos) + "\n\n" + addition + content.substring(insertPos)
    }
}
