package ru.vox.core.agent

/**
 * Separates short human replies (TTS / overlay) from technical ReAct context
 * such as [ScreenFailureContext] dumps (`Контекст экрана: pkg=…; узлы=[…]`).
 *
 * Full tool output stays in history for the LLM; only the spoken / primary
 * user-facing string is sanitized here.
 */
object UserFacingSpeechSanitizer {

    private val SCREEN_CONTEXT_BLOCK = Regex(
        """\s*Контекст экрана:\s*pkg=[^.;]*;\s*узлы=\[[^\]]*];\s*recovery=\[[^\]]*]\.?""",
        setOf(RegexOption.IGNORE_CASE),
    )
    private val PKG_FRAGMENT = Regex("""\bpkg\s*=\s*[^\s;,\]]+""", RegexOption.IGNORE_CASE)
    private val NODES_FRAGMENT = Regex("""\bузлы\s*=\s*\[[^\]]*]""", RegexOption.IGNORE_CASE)
    private val RECOVERY_FRAGMENT = Regex("""\brecovery\s*=\s*\[[^\]]*]""", RegexOption.IGNORE_CASE)
    private val READ_SCREEN_HINT = Regex(
        """\s*Оцени контекст через read_screen[^.]*\.?""",
        RegexOption.IGNORE_CASE,
    )
    private val DO_NOT_CLAIM = Regex(
        """\s*Не удалось отправить автоматически\.\s*Не сообщай пользователю, что сообщение отправлено\.?""",
        RegexOption.IGNORE_CASE,
    )
    private val JSON_NODE_ARRAY = Regex("""\[\s*\{\s*"id"\s*:.*?}]""", RegexOption.DOT_MATCHES_ALL)
    private val EXTRA_SPACES = Regex("""[ \t]{2,}""")
    private val EXTRA_BLANK_LINES = Regex("""\n{3,}""")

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
        val firstSentence = out.split(Regex("""(?<=[.!?])\s+""")).firstOrNull()?.trim().orEmpty()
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
