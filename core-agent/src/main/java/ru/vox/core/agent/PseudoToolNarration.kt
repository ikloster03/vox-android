package ru.vox.core.agent

/**
 * Detects and rewrites hallucinated / leaked raw UI command text that DeepSeek
 * (and similar models) copy into plain assistant replies with `tools=[]`.
 *
 * Examples of poisoned text:
 * - `Открыто: Часы\nclick 27\nclick 27.`
 * - `Opened: Clock\nclick 12`
 * - `open_app com.android.deskclock`
 * - `Открыто: Часы error: node required Прокручиваю экран Нажимаю Включено …`
 */
object PseudoToolNarration {

    // Android-ICU: escape `]` outside character classes when needed.
    private const val CLICK_CMD_SRC = """(?i)\b(?:long[_-]?click|click)\s+\d+\b"""
    private const val SCROLL_CMD_SRC = """(?i)\bscroll\s+\d+\b"""
    private const val SET_TEXT_CMD_SRC = """(?i)\b(?:set_text|type)\s+\S+"""
    private const val OPEN_APP_CMD_SRC = """(?i)\bopen_app\b(?:\s+\S+)?"""
    private const val OPEN_URL_CMD_SRC = """(?i)\bopen_url\b(?:\s+\S+)?"""
    private const val NAV_BACK_CMD_SRC = """(?i)\b(?:navigate_back|ui_action)\b"""
    private const val OPENED_LINE_SRC = """(?i)^\s*(?:Открыто|Opened)\s*:\s*.+$"""
    private const val RAW_LINE_SRC =
        """(?i)^\s*(?:(?:long[_-]?click|click|scroll)\s+\d+|open_app\b.*|open_url\b.*|set_text\b.*|type\b.*|navigate_back\b.*)\s*\.?\s*$"""
    private const val ERROR_LINE_SRC = """(?i)\berror\s*:\s*\S+"""
    private const val STEP_SPEECH_SRC =
        """(?i)(?:Прокручиваю экран|Scrolling the screen|Нажимаю\s+\S+|Tapping\s+\S+|""" +
            """Ввожу текст|Entering text|Возвращаюсь на|Going back|Открываю\s+\S+|Opening\s+\S+|""" +
            """Включаю\s+\S+|Выключаю\s+\S+|Turning (?:on|off)\s+\S+)"""

    private val CLICK_CMD = Regex(CLICK_CMD_SRC)
    private val SCROLL_CMD = Regex(SCROLL_CMD_SRC)
    private val SET_TEXT_CMD = Regex(SET_TEXT_CMD_SRC)
    private val OPEN_APP_CMD = Regex(OPEN_APP_CMD_SRC)
    private val OPEN_URL_CMD = Regex(OPEN_URL_CMD_SRC)
    private val NAV_BACK_CMD = Regex(NAV_BACK_CMD_SRC)
    private val OPENED_LINE = Regex(OPENED_LINE_SRC, RegexOption.MULTILINE)
    private val RAW_LINE = Regex(RAW_LINE_SRC, RegexOption.MULTILINE)
    private val ERROR_LINE = Regex(ERROR_LINE_SRC)
    private val STEP_SPEECH = Regex(STEP_SPEECH_SRC)

    /** Patterns exposed for ICU safety tests. */
    val PATTERN_SOURCES: List<String> = listOf(
        CLICK_CMD_SRC,
        SCROLL_CMD_SRC,
        SET_TEXT_CMD_SRC,
        OPEN_APP_CMD_SRC,
        OPEN_URL_CMD_SRC,
        NAV_BACK_CMD_SRC,
        OPENED_LINE_SRC,
        RAW_LINE_SRC,
        ERROR_LINE_SRC,
        STEP_SPEECH_SRC,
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
        if (OPEN_URL_CMD.containsMatchIn(trimmed)) return true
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
            OPEN_URL_CMD.containsMatchIn(text) ||
            hasRawCommandLines(text)

    /**
     * True for technical tool noise / step-TTS dumps that must not reach the user
     * as a final reply (e.g. `error: node required` + «Прокручиваю экран» + «Нажимаю …»).
     */
    fun looksLikeRawStepDump(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        if (ERROR_LINE.containsMatchIn(trimmed)) return true
        val stepHits = STEP_SPEECH.findAll(trimmed).count()
        if (stepHits >= 2) return true
        val opened = Regex("""(?i)(?:Открыто|Opened)\s*:""").containsMatchIn(trimmed)
        if (opened && stepHits >= 1) return true
        if (opened && ERROR_LINE.containsMatchIn(trimmed)) return true
        // Collapsed single-line glue without newlines.
        if (stepHits >= 1 && ERROR_LINE.containsMatchIn(trimmed)) return true
        return false
    }

    fun isTechnicalToolNoise(output: String): Boolean {
        val trimmed = output.trim()
        if (trimmed.isEmpty()) return true
        if (trimmed.startsWith("error:", ignoreCase = true)) return true
        if (trimmed.startsWith("needs_confirmation:", ignoreCase = true)) return true
        return false
    }

    /**
     * Rewrite poisoned assistant text for chat storage / LLM context.
     * Natural replies without raw commands are returned unchanged.
     */
    fun sanitizeForChat(text: String, locale: AgentLocale = AgentLocale.RU): String {
        val stripped = AssistantMetaTags.strip(text)
        if (looksLikeRawJsonDump(stripped) || containsToolResultJson(stripped)) {
            val human = humanizeToolOutput(stripped, locale)
            return human.ifBlank { humanSummary(stripped, locale) }
        }
        if (
            !looksLikePseudoExecution(stripped) &&
            !containsRawUiCommands(stripped) &&
            !looksLikeRawStepDump(stripped)
        ) {
            return stripped
        }
        return humanSummary(stripped, locale)
    }

    /** Soften a single tool-output line used in fallbacks (never `click 12`). */
    fun humanizeToolOutput(output: String, locale: AgentLocale = AgentLocale.RU): String {
        val trimmed = output.trim()
        if (trimmed.isEmpty()) return trimmed
        if (isTechnicalToolNoise(trimmed)) return ""
        if (looksLikeRawJsonDump(trimmed) || containsToolResultJson(trimmed)) {
            extractHumanMessages(trimmed).joinToString(" ").trim()
                .takeIf { it.isNotBlank() }
                ?.let { return it }
            return when (locale) {
                AgentLocale.RU -> "Выполнил действие на устройстве."
                AgentLocale.EN -> "Completed a device action."
            }
        }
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
            // Cut trailing glued technical noise on the same line.
            ?.replace(Regex("""(?i)\s*(?:error\s*:.*|Прокручиваю.*|Нажимаю.*|Scrolling.*|Tapping.*)$"""), "")
            ?.trim()
            ?.takeIf { it.isNotBlank() && it.length <= 64 }
    }

    private fun hasRawCommandLines(text: String): Boolean =
        RAW_LINE.containsMatchIn(text)

    /**
     * True for screen trees, post-action payloads, wait_for JSON, bare `[]`,
     * and concatenations like `{"message":…,"screen":[]} []`.
     */
    fun looksLikeRawJsonDump(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        if (trimmed == "[]" || trimmed == "{}") return true
        if (containsToolResultJson(trimmed)) return true
        if (!(trimmed.startsWith("{") || trimmed.startsWith("["))) return false
        if (trimmed.contains("\"cls\"")) return true
        if (trimmed.contains("\"screen\"")) return true
        if (trimmed.contains("\"message\"") && trimmed.contains("\"outcome\"")) return true
        if (trimmed.contains("\"matched\"") && trimmed.contains("\"elapsed_ms\"")) return true
        return trimmed.length > 80 &&
            (trimmed.contains("\"id\"") || trimmed.contains("\"package_name\""))
    }

    fun containsToolResultJson(text: String): Boolean {
        val t = text.trim()
        if (t.contains("\"screen\"") && (t.contains('{') || t.contains('['))) return true
        if (t.contains("\"message\"") && t.contains("\"outcome\"")) return true
        if (Regex("""\[\s*\]""").containsMatchIn(t) && t.contains('{')) return true
        return false
    }

    /** Pull human `message` fields out of one or more JSON tool payloads. */
    fun extractHumanMessages(text: String): List<String> {
        val out = ArrayList<String>()
        val matcher = Regex(""""message"\s*:\s*"((?:\\.|[^"\\])*)"""").findAll(text)
        for (m in matcher) {
            val raw = m.groupValues.getOrNull(1) ?: continue
            val decoded = raw
                .replace("\\\"", "\"")
                .replace("\\n", "\n")
                .replace("\\\\", "\\")
                .trim()
            if (decoded.isNotBlank()) out.add(decoded.trimEnd('.'))
        }
        return out.distinct()
    }
}
