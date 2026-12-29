package ru.vox.feature.a11y.explorer

/**
 * Structural screen fingerprint for explorer settle / stall / progress.
 * Ignores volatile CGM-style churn: numeric/time text, charts, live regions,
 * and progress bars. Progress = new structure or new recipe, not text churn.
 */
object ExplorerStructuralFingerprint {

    private val NUMERIC_ONLY = Regex("""^\s*[\d]+([.,]\d+)?\s*%?\s*$""")
    private val TIME_LIKE = Regex(
        """^\s*(?:""" +
            """\d{1,2}:\d{2}(?::\d{2})?""" + // 12:34 / 12:34:56
            """|\d+\s*(?:s|sec|secs|second|seconds|м|мин|сек|ms)\b""" +
            """|(?:сегодня|вчера|today|yesterday)\b""" +
            """)""",
        RegexOption.IGNORE_CASE,
    )
    private val CHART_HINT = Regex(
        """chart|graph|sparkline|plot|canvas|surfaceview|waveform|glucose|cgm""",
        RegexOption.IGNORE_CASE,
    )
    private val PROGRESS_HINT = Regex(
        """progressbar|progress_bar|seekbar|seek_bar|loading|indeterminate""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Stable fingerprint of [snapshot] layout for settle/stall/progress.
     */
    fun of(snapshot: ExplorerScreenSnapshot): String {
        val parts = snapshot.nodes
            .asSequence()
            .filterNot { isVolatileNode(it) }
            .map { structuralToken(it) }
            .filter { it.isNotBlank() }
            .sorted()
            .take(48)
            .toList()
        return buildString {
            append(snapshot.packageName.orEmpty().lowercase())
            append('|')
            append("n=").append(parts.size)
            append('|')
            append(parts.joinToString(";"))
        }
    }

    fun isVolatileNode(node: ExplorerNode): Boolean {
        if (node.isLiveRegion) return true
        if (isProgressBar(node)) return true
        if (isChartOrGraph(node)) return true
        // Pure value labels with no viewId still churn (glucose number TextViews).
        val label = node.displayLabel()
        if (isVolatileText(label) && node.viewIdResourceName.isNullOrBlank()) {
            return true
        }
        return false
    }

    fun isVolatileText(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        val t = text.trim()
        if (t.length > 64) return false
        if (NUMERIC_ONLY.matches(t)) return true
        if (TIME_LIKE.containsMatchIn(t) && t.length <= 32) return true
        // Compact glucose-like "6.2 mmol" / "112 mg/dL"
        if (Regex("""^\d+([.,]\d+)?\s*(mmol|mg/?dl|%|bpm|kcal)?$""", RegexOption.IGNORE_CASE)
                .matches(t)
        ) {
            return true
        }
        return false
    }

    fun isChartOrGraph(node: ExplorerNode): Boolean {
        val blob = classAndId(node)
        return CHART_HINT.containsMatchIn(blob)
    }

    fun isProgressBar(node: ExplorerNode): Boolean {
        val blob = classAndId(node)
        return PROGRESS_HINT.containsMatchIn(blob) ||
            blob.contains("android.widget.progressbar", ignoreCase = true)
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
        // Non-volatile labels help distinguish tabs; skip pure numbers/times.
        val label = node.displayLabel().lowercase().trim().take(40)
        val labelPart = when {
            label.isBlank() || isVolatileText(label) -> ""
            else -> label
        }
        return listOf(cls, id, flags, labelPart)
            .filter { it.isNotEmpty() }
            .joinToString(":")
    }

    private fun classAndId(node: ExplorerNode): String =
        listOf(
            node.className.orEmpty(),
            node.viewIdResourceName.orEmpty(),
            node.contentDescription.orEmpty(),
        ).joinToString(" ")
}
