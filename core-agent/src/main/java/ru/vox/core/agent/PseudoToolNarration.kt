package ru.vox.core.agent

/**
 * Detects and rewrites hallucinated / leaked raw UI command text that DeepSeek
 * (and similar models) copy into plain assistant replies with `tools=[]`.
 *
 * Examples of poisoned text:
 * - `Открыто: Часы\nclick 27\nclick 27.`
 * - `Opened: Clock\nclick 12`
 * - `open_app com.android.deskclock`
 */
object PseudoToolNarration {

    // Android-ICU: escape `]` outside character classes when needed.
    private const val CLICK_CMD_SRC = """(?i)\b(?:long[_-]?click|click)\s+\d+\b"""
    private const val SCROLL_CMD_SRC = """(?i)\bscroll\s+\d+\b"""
    private const val SET_TEXT_CMD_SRC = """(?i)\b(?:set_text|type)\s+\S+"""
    private const val OPEN_APP_CMD_SRC = """(?i)\bopen_app\b(?:\s+\S+)?"""
    private const val NAV_BACK_CMD_SRC = """(?i)\b(?:navigate_back|ui_action)\b"""
    private const val OPENED_LINE_SRC = """(?i)^\s*(?:Открыто|Opened)\s*:\s*.+$"""
    private const val RAW_LINE_SRC =
        """(?i)^\s*(?:(?:long[_-]?click|click|scroll)\s+\d+|open_app\b.*|set_text\b.*|type\b.*|navigate_back\b.*)\s*\.?\s*$"""

    private val CLICK_CMD = Regex(CLICK_CMD_SRC)
    private val SCROLL_CMD = Regex(SCROLL_CMD_SRC)
    private val SET_TEXT_CMD = Regex(SET_TEXT_CMD_SRC)
    private val OPEN_APP_CMD = Regex(OPEN_APP_CMD_SRC)
    private val NAV_BACK_CMD = Regex(NAV_BACK_CMD_SRC)
    private val OPENED_LINE = Regex(OPENED_LINE_SRC, RegexOption.MULTILINE)
    private val RAW_LINE = Regex(RAW_LINE_SRC, RegexOption.MULTILINE)

    /** Patterns exposed for ICU safety tests. */
    val PATTERN_SOURCES: List<String> = listOf(
        CLICK_CMD_SRC,
        SCROLL_CMD_SRC,
        SET_TEXT_CMD_SRC,
        OPEN_APP_CMD_SRC,
        NAV_BACK_CMD_SRC,
        OPENED_LINE_SRC,
        RAW_LINE_SRC,
    )

    /**
     * True when [text] looks like raw tool/UI command dump rather than a
     * natural-language assistant reply.
     *
     * A lone human «Открыто: Часы» / “Opened: Clock” (real open_app result) is NOT
     * treated as pseudo — only when paired with raw command lines or when the
     * reply itself is raw `open_app` / `click N` text.
     */
    fun looksLikePseudoExecution(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        if (CLICK_CMD.containsMatchIn(trimmed)) return true
        if (SCROLL_CMD.containsMatchIn(trimmed)) return true
        if (SET_TEXT_CMD.containsMatchIn(trimmed)) return true
        if (OPEN_APP_CMD.containsMatchIn(trimmed)) return true
        if (NAV_BACK_CMD.containsMatchIn(trimmed) && hasRawCommandLines(trimmed)) return true
        val opened = OPENED_LINE.containsMatchIn(trimmed)
        if (opened && hasRawCommandLines(trimmed)) return true
        return false
    }

    fun containsRawUiCommands(text: String): Boolean =
        CLICK_CMD.containsMatchIn(text) ||
            SCROLL_CMD.containsMatchIn(text) ||
            SET_TEXT_CMD.containsMatchIn(text) ||
            OPEN_APP_CMD.containsMatchIn(text) ||
            hasRawCommandLines(text)

    /**
     * Rewrite poisoned assistant text for chat storage / LLM context.
     * Natural replies without raw commands are returned unchanged.
     */
    fun sanitizeForChat(text: String, locale: AgentLocale = AgentLocale.RU): String {
        val stripped = AssistantMetaTags.strip(text)
        if (!looksLikePseudoExecution(stripped) && !containsRawUiCommands(stripped)) {
            return stripped
        }
        return humanSummary(stripped, locale)
    }

    /** Soften a single tool-output line used in fallbacks (never `click 12`). */
    fun humanizeToolOutput(output: String, locale: AgentLocale = AgentLocale.RU): String {
        val trimmed = output.trim()
        if (trimmed.isEmpty()) return trimmed
        if (looksLikeRawJsonDump(trimmed)) return trimmed
        val click = CLICK_CMD.matchEntire(trimmed.trimEnd('.'))
        if (click != null) {
            return when (locale) {
                AgentLocale.RU -> "Нажал кнопку"
                AgentLocale.EN -> "Tapped a control"
            }
        }
        val scroll = SCROLL_CMD.matchEntire(trimmed.trimEnd('.'))
        if (scroll != null) {
            return when (locale) {
                AgentLocale.RU -> "Прокрутил экран"
                AgentLocale.EN -> "Scrolled the screen"
            }
        }
        if (Regex("""(?i)^set_text\s+\d+""").containsMatchIn(trimmed) ||
            Regex("""(?i)^type\s+""").containsMatchIn(trimmed)
        ) {
            return when (locale) {
                AgentLocale.RU -> "Ввёл текст"
                AgentLocale.EN -> "Entered text"
            }
        }
        if (Regex("""(?i)^navigate_back""").containsMatchIn(trimmed)) {
            return when (locale) {
                AgentLocale.RU -> "Нажал «Назад»"
                AgentLocale.EN -> "Went back"
            }
        }
        // Keep human «Открыто: Часы» as-is for real open_app results.
        return trimmed
    }

    fun humanSummary(text: String, locale: AgentLocale = AgentLocale.RU): String {
        val openedName = extractOpenedName(text)
        return when (locale) {
            AgentLocale.RU -> when {
                openedName != null -> "Открыл $openedName и выполнил шаги на экране."
                else -> "Выполнил действия на устройстве."
            }
            AgentLocale.EN -> when {
                openedName != null -> "Opened $openedName and completed on-screen steps."
                else -> "Completed device actions."
            }
        }
    }

    private fun extractOpenedName(text: String): String? {
        val m = Regex(
            """(?i)(?:Открыто|Opened)\s*:\s*(.+)""",
        ).find(text) ?: return null
        return m.groupValues.getOrNull(1)
            ?.lineSequence()
            ?.firstOrNull()
            ?.trim()
            ?.trimEnd('.')
            ?.takeIf { it.isNotBlank() && it.length <= 64 }
    }

    private fun hasRawCommandLines(text: String): Boolean =
        RAW_LINE.containsMatchIn(text)

    private fun looksLikeRawJsonDump(text: String): Boolean {
        val trimmed = text.trim()
        return (trimmed.startsWith("[") || trimmed.startsWith("{")) &&
            trimmed.length > 120 &&
            trimmed.contains("\"cls\"")
    }
}
