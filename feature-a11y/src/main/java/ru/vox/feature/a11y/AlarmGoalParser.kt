package ru.vox.feature.a11y

/**
 * Parses alarm enable/disable/cancel goals from a user instruction.
 * «Отмени» always means switch OFF (never delete).
 */
object AlarmGoalParser {

    /**
     * @param previousAlarmTime HH:mm from the prior clock task / ActionMemory when
     *   the user says «этот будильник» without an explicit time.
     */
    fun parse(
        instruction: String,
        previousAlarmTime: String? = null,
    ): List<AlarmGoalVerifier.Goal> {
        val text = instruction.trim()
        if (text.isEmpty()) return emptyList()
        val lower = text.lowercase().replace('ё', 'е')
        if (!looksLikeAlarmRequest(lower)) return emptyList()

        val goals = mutableListOf<AlarmGoalVerifier.Goal>()
        val prior = ToggleSetPolicy.normalizeTime(previousAlarmTime.orEmpty())
        val hasCancel = CANCEL_RE.containsMatchIn(lower) || DISABLE_RE.containsMatchIn(lower)
        val hasSet = ENABLE_RE.containsMatchIn(lower) || SET_RE.containsMatchIn(lower)
        val (cancelClause, setClause) = splitCancelAndSet(text, lower)

        // Cancel / disable clauses.
        if (hasCancel) {
            when {
                THIS_ALARM_RE.containsMatchIn(lower) && prior != null -> {
                    goals += AlarmGoalVerifier.Goal(
                        timeHhMm = prior,
                        desiredChecked = false,
                        fromPreviousContext = true,
                    )
                }
                else -> {
                    val cancelTimes = extractAllTimes(cancelClause.ifBlank { text })
                        .filter { t ->
                            // In mixed cancel+set, ignore times that only appear in the set clause.
                            if (!hasSet) true
                            else setClause.isBlank() ||
                                !extractAllTimes(setClause).contains(t) ||
                                extractAllTimes(cancelClause).contains(t)
                        }
                    for (t in cancelTimes) {
                        goals += AlarmGoalVerifier.Goal(t, desiredChecked = false)
                    }
                }
            }
        }

        // Enable / set clauses.
        if (hasSet) {
            val setSource = setClause.ifBlank { text }
            val times = extractAllTimes(setSource).ifEmpty {
                extractSpokenTimes(setSource).ifEmpty { extractAllTimes(text) }
            }
            val cancelTimes = goals.filter { !it.desiredChecked }.map { it.timeHhMm }.toSet()
            for (t in times) {
                if (t in cancelTimes) continue
                if (goals.any { it.timeHhMm == t && it.desiredChecked }) continue
                goals += AlarmGoalVerifier.Goal(t, desiredChecked = true)
            }
        }

        // Deduplicate while preserving order (prefer last intent for same time).
        val byTime = linkedMapOf<String, AlarmGoalVerifier.Goal>()
        for (g in goals) {
            byTime[g.timeHhMm] = g
        }
        return byTime.values.toList()
    }

    fun looksLikeAlarmRequest(lower: String): Boolean {
        return lower.contains("будильник") || lower.contains("alarm")
    }

    fun extractAllTimes(text: String): List<String> {
        val out = linkedSetOf<String>()
        for (m in TIME_RE.findAll(text)) {
            ToggleSetPolicy.normalizeTime(m.value)?.let { out += it }
        }
        out.addAll(extractSpokenTimes(text))
        return out.toList()
    }

    /**
     * «13 часов 30 минут», «на 13:30», «на 1 час тридцать минут».
     */
    fun extractSpokenTimes(text: String): List<String> {
        val out = linkedSetOf<String>()
        for (m in SPOKEN_HM_RE.findAll(text.lowercase().replace('ё', 'е'))) {
            val h = m.groupValues[1].toIntOrNull() ?: continue
            val min = m.groupValues[2].toIntOrNull() ?: continue
            if (h in 0..23 && min in 0..59) {
                out += "%02d:%02d".format(h, min)
            }
        }
        // «на 1 час тридцать минут» / «на час тридцать»
        val hourThirty = Regex(
            """(?:на\s+)?(\d{1,2})\s*час(?:а|ов)?\s+(тридцать|30)""",
        ).find(text.lowercase().replace('ё', 'е'))
        if (hourThirty != null) {
            val h = hourThirty.groupValues[1].toIntOrNull()
            if (h != null && h in 0..23) out += "%02d:30".format(h)
        }
        return out.toList()
    }

    /**
     * Splits «отмени … и поставь …» into cancel vs set clauses so times do not leak.
     */
    private fun splitCancelAndSet(text: String, lower: String): Pair<String, String> {
        val splitters = listOf(
            " и поставь ", " и поставить ", " и включи ", " и включить ",
            " and set ", " and enable ", " and turn on ",
        )
        for (splitter in splitters) {
            val idx = lower.indexOf(splitter)
            if (idx > 0) {
                return text.substring(0, idx) to text.substring(idx + splitter.length)
            }
        }
        val setIdx = listOf("поставь", "поставить", "включи", "включить", "set an alarm", "enable")
            .map { lower.indexOf(it) }
            .filter { it >= 0 }
            .minOrNull()
        val cancelIdx = listOf("отмени", "отменить", "убери", "выключи", "выключить", "cancel", "disable")
            .map { lower.indexOf(it) }
            .filter { it >= 0 }
            .minOrNull()
        if (cancelIdx != null && setIdx != null && cancelIdx < setIdx) {
            return text.substring(0, setIdx) to text.substring(setIdx)
        }
        if (setIdx != null && cancelIdx == null) {
            return "" to text
        }
        if (cancelIdx != null && setIdx == null) {
            return text to ""
        }
        return text to text
    }

    private val CANCEL_RE = Regex("""\b(отмени|отменить|убери|выключи|выключить)\b""")
    private val DISABLE_RE = Regex("""\b(disable|turn off|cancel)\b""")
    private val ENABLE_RE = Regex("""\b(включи|включить|enable|turn on)\b""")
    private val SET_RE = Regex("""\b(поставь|поставить|set)\b""")
    private val THIS_ALARM_RE = Regex("""\b(этот|этого|данн\w*)\s+будильник""")
    private val TIME_RE = Regex("""\b([01]?\d|2[0-3]):([0-5]\d)\b""")
    private val SPOKEN_HM_RE = Regex(
        """\b([01]?\d|2[0-3])\s*час(?:а|ов)?\s+(\d{1,2})\s*минут""",
    )
}
