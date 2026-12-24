package ru.vox.assistant.ui.notes

/**
 * Pure helpers for the Pure Writer–style word / cursor-position counter.
 * Word boundaries: Unicode letters/digits sequences separated by whitespace or punctuation.
 */
object PureWriterWordCounter {
    private val WORD = Regex("[\\p{L}\\p{N}]+")

    data class WordSpan(val index: Int, val start: Int, val end: Int)

    fun words(text: String): List<WordSpan> {
        if (text.isEmpty()) return emptyList()
        return WORD.findAll(text).mapIndexed { i, match ->
            WordSpan(index = i + 1, start = match.range.first, end = match.range.last + 1)
        }.toList()
    }

    fun countWords(text: String): Int = words(text).size

    /**
     * 1-based index of the word containing [cursor], or the nearest preceding word.
     * Returns 0 when there are no words.
     */
    fun wordIndexAtCursor(text: String, cursor: Int): Int {
        val spans = words(text)
        if (spans.isEmpty()) return 0
        val clamped = cursor.coerceIn(0, text.length)
        spans.firstOrNull { clamped in it.start until it.end }?.let { return it.index }
        spans.lastOrNull { it.end <= clamped }?.let { return it.index }
        return spans.first().index
    }

    fun formatCounter(currentWord: Int, totalWords: Int): String =
        "${currentWord.coerceAtLeast(0)}/${totalWords.coerceAtLeast(0)}"
}
