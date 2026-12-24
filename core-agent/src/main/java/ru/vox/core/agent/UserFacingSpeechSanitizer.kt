package ru.vox.core.agent

/**
 * Separates short human replies (TTS / overlay) from technical ReAct context
 * such as [ScreenFailureContext] dumps (`Контекст экрана: pkg=…; узлы=[…]`).
 *
 * Full tool output stays in history for the LLM; only the spoken / primary
 * user-facing string is sanitized here.
 *
 * Patterns MUST stay Android-ICU-safe: escape literal `}` / `]` outside
 * character classes / quantifiers (`com.android.icu.util.regex`).
 */
object UserFacingSpeechSanitizer {

    /** Exposed for ICU regression tests — keep in sync with private Regex below. */
    val PATTERN_SOURCES: List<String> = listOf(
        SCREEN_CONTEXT_BLOCK_SRC,
        PKG_FRAGMENT_SRC,
        NODES_FRAGMENT_SRC,
        RECOVERY_FRAGMENT_SRC,
        READ_SCREEN_HINT_SRC,
        DO_NOT_CLAIM_SRC,
        JSON_NODE_ARRAY_SRC,
        EXTRA_SPACES_SRC,
        EXTRA_BLANK_LINES_SRC,
        FIRST_SENTENCE_SPLIT_SRC,
    )

    // Closing `]` after `[^\]]*` MUST be escaped for Android ICU.
    private const val SCREEN_CONTEXT_BLOCK_SRC =
        """\s*Контекст экрана:\s*pkg=[^.;]*;\s*узлы=\[[^\]]*\];\s*recovery=\[[^\]]*\]\.?"""
    private const val PKG_FRAGMENT_SRC = """\bpkg\s*=\s*[^\s;,\]]+"""
    private const val NODES_FRAGMENT_SRC = """\bузлы\s*=\s*\[[^\]]*\]"""
    private const val RECOVERY_FRAGMENT_SRC = """\brecovery\s*=\s*\[[^\]]*\]"""
    private const val READ_SCREEN_HINT_SRC =
        """\s*Оцени контекст через read_screen[^.]*\.?"""
    private const val DO_NOT_CLAIM_SRC =
        """\s*Не удалось отправить автоматически\.\s*Не сообщай пользователю, что сообщение отправлено\.?"""
    // Escape `}` and trailing `]` — Android ICU rejects bare literals here.
    private const val JSON_NODE_ARRAY_SRC = """\[\s*\{\s*"id"\s*:.*?\}\]"""
    private const val EXTRA_SPACES_SRC = """[ \t]{2,}"""
    private const val EXTRA_BLANK_LINES_SRC = """\n{3,}"""
    private const val FIRST_SENTENCE_SPLIT_SRC = """(?<=[.!?])\s+"""

    private val SCREEN_CONTEXT_BLOCK = Regex(
        SCREEN_CONTEXT_BLOCK_SRC,
        setOf(RegexOption.IGNORE_CASE),
    )
    private val PKG_FRAGMENT = Regex(PKG_FRAGMENT_SRC, RegexOption.IGNORE_CASE)
    private val NODES_FRAGMENT = Regex(NODES_FRAGMENT_SRC, RegexOption.IGNORE_CASE)
    private val RECOVERY_FRAGMENT = Regex(RECOVERY_FRAGMENT_SRC, RegexOption.IGNORE_CASE)
    private val READ_SCREEN_HINT = Regex(
        READ_SCREEN_HINT_SRC,
        RegexOption.IGNORE_CASE,
    )
    private val DO_NOT_CLAIM = Regex(
        DO_NOT_CLAIM_SRC,
        RegexOption.IGNORE_CASE,
    )
    // Escape `}` for Android ICU; `]` after `\}` remains a literal close-bracket.
    private val JSON_NODE_ARRAY = Regex(
        JSON_NODE_ARRAY_SRC,
        RegexOption.DOT_MATCHES_ALL,
    )
    private val EXTRA_SPACES = Regex(EXTRA_SPACES_SRC)
    private val EXTRA_BLANK_LINES = Regex(EXTRA_BLANK_LINES_SRC)
    private val FIRST_SENTENCE_SPLIT = Regex(FIRST_SENTENCE_SPLIT_SRC)

    fun containsScreenDump(text: String): Boolean =
        text.contains("Контекст экрана:", ignoreCase = true) ||
            text.contains("узлы=[", ignoreCase = true) ||
            text.contains("recovery=[", ignoreCase = true) ||
            PKG_FRAGMENT.containsMatchIn(text)

    /**
     * Strip technical screen dumps and internal agent hints, leaving a short
     * human sentence suitable for TTS.
     */
    fun forSpeech(text: String): String {
        if (text.isBlank()) return text
        if (
            PseudoToolNarration.looksLikeRawJsonDump(text) ||
            PseudoToolNarration.containsToolResultJson(text)
        ) {
            val human = PseudoToolNarration.humanizeToolOutput(text)
            if (human.isNotBlank()) return ensureTerminalPunctuation(human)
        }
        var out = AssistantMetaTags.strip(text)
        out = out.replace(SCREEN_CONTEXT_BLOCK, " ")
        out = out.replace(READ_SCREEN_HINT, " ")
        out = out.replace(DO_NOT_CLAIM, " ")
        out = out.replace(JSON_NODE_ARRAY, " ")
        out = out.replace(NODES_FRAGMENT, " ")
        out = out.replace(RECOVERY_FRAGMENT, " ")
        out = out.replace(PKG_FRAGMENT, " ")
        out = out.replace(EXTRA_BLANK_LINES, "\n\n")
        out = out.replace(EXTRA_SPACES, " ").trim()
        out = out.trim(' ', '.', ';', ',')
        if (out.isBlank() && containsScreenDump(text)) {
            return fallbackFromReason(text)
        }
        if (out.isBlank()) return text.trim().take(120)
        // Keep the first human sentence if a long technical tail remains.
        val firstSentence = out.split(FIRST_SENTENCE_SPLIT).firstOrNull()?.trim().orEmpty()
        val candidate = when {
            firstSentence.isNotBlank() && firstSentence.length <= 180 -> firstSentence
            out.length <= 180 -> out
            else -> out.take(160).trimEnd() + "…"
        }
        return ensureTerminalPunctuation(candidate)
    }

    private fun fallbackFromReason(raw: String): String {
        val before = raw.substringBefore("Контекст экрана", missingDelimiterValue = raw)
            .substringBefore("pkg=", missingDelimiterValue = raw)
            .trim()
            .trimEnd('.', ';', ',')
        return when {
            before.contains("Не удалось нажать Отправить", ignoreCase = true) ->
                "Не удалось нажать кнопку отправки в Telegram."
            before.contains("текст остался в поле", ignoreCase = true) ->
                "Не удалось отправить сообщение в Telegram."
            before.contains("Кнопка Отправить не найдена", ignoreCase = true) ->
                "Не удалось найти кнопку отправки в Telegram."
            before.isNotBlank() && before.length <= 160 ->
                ensureTerminalPunctuation(before)
            else -> "Не удалось выполнить действие на экране."
        }
    }

    private fun ensureTerminalPunctuation(text: String): String {
        val t = text.trim()
        if (t.isEmpty()) return t
        return if (t.last() in charArrayOf('.', '!', '?')) t else "$t."
    }
}
