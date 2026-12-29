package ru.vox.feature.a11y.explorer

/**
 * Structural screen fingerprint for explorer settle / stall / progress.
 * Built from class, viewId and the clickable/scrollable layout. Volatile content
 * (numeric or time-like text, charts, live regions, progress bars) is ignored.
 */
object ExplorerStructuralFingerprint {

    private val DIGITS = Regex("""\d+(?:[.,:/]\d+)*""")
    private val NUMERIC_OR_TIME = Regex(
        """^[\s\d.,:+\-–/%°×xX()]*$""",
    )
    private const val UNIT =
        """(?:mmol(?:/l)?|mg/dl|ммоль(?:/л)?|мг/дл|%|bpm|уд/мин|kcal|ккал|""" +
            """ms|secs?|seconds?|s|mins?|minutes?|m|hrs?|hours?|h|days?|d|""" +
            """мс|сек|секунд[аы]?|с|мин|минут[аы]?|м|час(?:а|ов)?|ч|дн(?:я|ей)?|д|""" +
            """am|pm|°c|°f|kg|кг|km|км|steps|шагов)"""
    private val MEASUREMENT = Regex(
        """^(?:[\s\d.,:+\-–/]+\s*$UNIT\.?\s*)+(?:ago|назад|left|осталось)?$""",
        RegexOption.IGNORE_CASE,
    )
    private val TIME_PHRASE = Regex(
        """^(?:(?:updated|обновлено|last|последнее|sync|синхронизация)\s*:?\s*)?""" +
            """(?:just now|now|today|yesterday|только что|сейчас|сегодня|вчера|""" +
            """\d+\s*(?:s|sec|seconds?|min|mins|minutes?|h|hours?|сек|мин|минут[аы]?|ч|час(?:а|ов)?)""" +
            """\s*(?:ago|назад|left|осталось)?)$""",
        RegexOption.IGNORE_CASE,
    )
    private val CHART_ID = Regex(
        """chart|(?<!para)graph|sparkline|plotview|plot_|waveform|histogram|canvas""",
        RegexOption.IGNORE_CASE,
    )
    private val CHART_TEXT = Regex(
        """\b(?:chart|graph|plot)\b|график|диаграмм""",
        RegexOption.IGNORE_CASE,
    )
    private val NAV_ID = Regex("""tab|nav|menu|button|btn""", RegexOption.IGNORE_CASE)
    private val PROGRESS_ID = Regex(
        """progress|seek_?bar|loading_?indicator""",
        RegexOption.IGNORE_CASE,
    )

    /** Stable fingerprint of [snapshot] layout for settle/stall/progress. */
    fun of(snapshot: ExplorerScreenSnapshot): String {
        val parts = snapshot.nodes
            .asSequence()
            .filterNot { isVolatileNode(it) }
            .map { structuralToken(it) }
            .sorted()
            .toList()
        return buildString {
            append(snapshot.packageName.orEmpty().lowercase())
            append("|n=").append(parts.size)
            append('|')
            append(parts.joinToString(";").hashCode().toUInt().toString(16))
            append(':')
            append(parts.sumOf { it.length })
        }
    }

    fun isVolatileNode(node: ExplorerNode): Boolean {
        if (node.isLiveRegion) return true
        if (isProgressBar(node)) return true
        if (isChartOrGraph(node)) return true
        // Anonymous value labels (glucose, chart ticks) may appear and disappear.
        val interactive = node.isClickable || node.isScrollable || node.isCheckable || node.isEditable
        return !interactive && node.viewIdResourceName.isNullOrBlank() && isVolatileText(label(node))
    }

    fun isVolatileText(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        val t = text.trim()
        if (t.length > 64) return false
        if (t.any { it.isDigit() }) {
            if (NUMERIC_OR_TIME.matches(t)) return true
            if (MEASUREMENT.matches(t)) return true
        }
        return TIME_PHRASE.matches(t)
    }

    fun isChartOrGraph(node: ExplorerNode): Boolean {
        if (CHART_ID.containsMatchIn(node.className.orEmpty())) return true
        val id = node.viewIdResourceName?.substringAfterLast('/').orEmpty()
        if (CHART_ID.containsMatchIn(id) && (!node.isClickable || !NAV_ID.containsMatchIn(id))) {
            return true
        }
        if (node.isClickable) return false
        val desc = node.contentDescription.orEmpty()
        return desc.isNotBlank() && CHART_TEXT.containsMatchIn(desc)
    }

    fun isProgressBar(node: ExplorerNode): Boolean {
        if (node.isProgress) return true
        val cls = node.className.orEmpty()
        if (PROGRESS_ID.containsMatchIn(cls)) return true
        val id = node.viewIdResourceName?.substringAfterLast('/').orEmpty()
        return !node.isClickable && PROGRESS_ID.containsMatchIn(id)
    }

    /**
     * Identity of a tappable control on its screen. Volatile labels fall back to
     * the control's structure and position so a changing value is not re-tapped.
     */
    fun actionKey(node: ExplorerNode): String {
        val cls = node.className?.substringAfterLast('.')?.lowercase().orEmpty()
        val id = node.viewIdResourceName?.substringAfterLast('/')?.lowercase().orEmpty()
        val text = label(node).lowercase()
        if (text.isNotEmpty() && !isVolatileNode(node) && !isVolatileText(text)) {
            return "$cls:$id:$text"
        }
        return "$cls:$id:${position(node)}"
    }

    private fun position(node: ExplorerNode): String {
        val left = node.left ?: return "n${node.id}"
        val top = node.top ?: return "n${node.id}"
        return "${left / 24},${top / 24}"
    }

    /** Label with numbers and times masked, used where a node has no viewId. */
    fun stableLabel(node: ExplorerNode): String {
        val raw = label(node)
        if (raw.isEmpty() || isVolatileText(raw)) return ""
        return DIGITS.replace(raw.lowercase(), "#").take(40)
    }

    private fun structuralToken(node: ExplorerNode): String {
        val cls = node.className?.substringAfterLast('.')?.lowercase().orEmpty()
        val id = node.viewIdResourceName?.substringAfterLast('/')?.lowercase().orEmpty()
        val flags = buildString {
            if (node.isClickable) append('C')
            if (node.isScrollable) append('S')
            if (node.isCheckable) append('K')
            if (node.isEditable) append('E')
        }
        // Nodes with a viewId are identified by structure alone. Anonymous nodes
        // (Compose, WebView) keep a masked label so distinct screens stay distinct.
        val labelPart = if (id.isEmpty()) stableLabel(node) else ""
        return "$cls:$id:$flags:$labelPart"
    }

    private fun label(node: ExplorerNode): String =
        (node.text?.takeIf { it.isNotBlank() } ?: node.contentDescription.orEmpty()).trim()
}
