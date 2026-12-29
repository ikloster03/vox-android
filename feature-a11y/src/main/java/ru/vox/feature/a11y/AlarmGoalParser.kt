package ru.vox.feature.a11y

import ru.vox.core.data.goal.GoalTimestampVerifier

/**
 * Parses alarm enable/disable/cancel goals from a user instruction.
 * «Отмени» always means switch OFF (never delete).
 */
object AlarmGoalParser {

    private enum class Intent { ON, OFF, OTHER }

    private data class Verb(val start: Int, val intent: Intent)

    /**
     * @param previousAlarmTime HH:mm from the prior clock task when the user says
     *   «этот будильник» without an explicit time.
     */
    fun parse(
        instruction: String,
        previousAlarmTime: String? = null,
    ): List<AlarmGoalVerifier.Goal> {
        val lower = normalize(instruction)
        if (lower.isEmpty() || !looksLikeAlarmRequest(lower)) return emptyList()
        if (isQuestion(lower)) return emptyList()
        val verbs = findVerbs(lower)
        if (verbs.isEmpty()) return emptyList()
        val prior = previousAlarmTime?.let { ToggleSetPolicy.normalizeTime(it) }
        val byTime = linkedMapOf<String, AlarmGoalVerifier.Goal>()
        verbs.forEachIndexed { index, verb ->
            if (verb.intent == Intent.OTHER) return@forEachIndexed
            val from = if (index == 0) 0 else verb.start
            val to = verbs.getOrNull(index + 1)?.start ?: lower.length
            val clause = lower.substring(from, to)
            val desired = verb.intent == Intent.ON
            val times = extractAllTimes(clause)
            if (times.isNotEmpty()) {
                for (t in times) byTime[t] = AlarmGoalVerifier.Goal(t, desired)
            } else if (prior != null && refersToPrevious(clause)) {
                byTime[prior] = AlarmGoalVerifier.Goal(prior, desired, fromPreviousContext = true)
            }
        }
        return byTime.values.toList()
    }

    fun looksLikeAlarmRequest(lower: String): Boolean =
        lower.contains("будильник") || lower.contains("alarm")

    fun extractAllTimes(text: String): List<String> {
        val lower = normalize(text)
        val found = mutableListOf<Pair<Int, String>>()
        val consumed = mutableListOf<IntRange>()
        fun add(range: IntRange, time: String?) {
            if (time == null || consumed.any { range.first <= it.last && it.first <= range.last }) return
            consumed += range
            found += range.first to time
        }
        for (m in CLOCK_RE.findAll(lower)) {
            val tail = lower.substring(m.range.last + 1).take(12)
            val base = GoalTimestampVerifier.extractClockTime(m.value) ?: continue
            val (h, min) = base.split(':').map { it.toInt() }
            add(m.range, GoalTimestampVerifier.formatClockTime(applyDayPart(h, tail), min))
        }
        for (m in SPOKEN_RE.findAll(lower)) {
            if (isRelative(lower, m.range.first)) continue
            val h = m.groupValues[1].toInt()
            val minRaw = m.groupValues[2]
            val min = minRaw.toIntOrNull() ?: MINUTE_WORDS[minRaw] ?: 0
            val tail = lower.substring(m.range.last + 1).take(12)
            add(m.range, GoalTimestampVerifier.formatClockTime(applyDayPart(h, tail), min))
        }
        for (m in SPACED_RE.findAll(lower)) {
            val h = m.groupValues[1].toInt()
            val min = m.groupValues[2].toInt()
            val tail = lower.substring(m.range.last + 1).take(12)
            add(m.range, GoalTimestampVerifier.formatClockTime(applyDayPart(h, tail), min))
        }
        for (m in HOUR_ONLY_RE.findAll(lower)) {
            val h = m.groupValues[1].toInt()
            val tail = lower.substring(m.range.last + 1).take(12)
            add(m.range, GoalTimestampVerifier.formatClockTime(applyDayPart(h, tail), 0))
        }
        return found.sortedBy { it.first }.map { it.second }.distinct()
    }

    private fun isRelative(lower: String, start: Int): Boolean {
        val before = lower.substring(0, start).trimEnd()
        return before.endsWith("через") || before.endsWith(" in") || before == "in"
    }

    private fun applyDayPart(hour: Int, tail: String): Int {
        val t = tail.trimStart(' ', ',')
        return when {
            t.startsWith("вечера") || t.startsWith("дня") || t.startsWith("pm") || t.startsWith("p.m") ->
                if (hour in 1..11) hour + 12 else hour
            t.startsWith("ночи") || t.startsWith("утра") || t.startsWith("am") || t.startsWith("a.m") ->
                if (hour == 12) 0 else hour
            else -> hour
        }
    }

    private fun refersToPrevious(clause: String): Boolean =
        PREVIOUS_RE.containsMatchIn(clause) || BARE_RE.containsMatchIn(clause)

    private fun isQuestion(lower: String): Boolean =
        QUESTION_RE.containsMatchIn(lower) && findVerbs(lower).none { it.intent != Intent.OTHER }

    private fun findVerbs(lower: String): List<Verb> {
        val out = mutableListOf<Verb>()
        for (m in VERB_RE.findAll(lower)) {
            val word = m.value
            val before = lower.substring(0, m.range.first).trimEnd()
            if (before == "не" || before.endsWith(" не") || before.endsWith("don't") || before.endsWith("do not")) {
                out += Verb(m.range.first, Intent.OTHER)
                continue
            }
            val intent = when {
                OFF_VERBS.any { word.startsWith(it) } -> Intent.OFF
                ON_VERBS.any { word.startsWith(it) } -> Intent.ON
                else -> Intent.OTHER
            }
            out += Verb(m.range.first, intent)
        }
        return out
    }

    private fun normalize(text: String): String = text.trim().lowercase().replace('ё', 'е')

    private val OFF_VERBS = listOf(
        "отмени", "отменить", "отключи", "отключить", "выключи", "выключить", "выруби",
        "убери", "убрать", "деактивируй", "disable", "turn off", "switch off", "cancel",
    )
    private val ON_VERBS = listOf(
        "поставь", "поставить", "поставьте", "установи", "установить", "заведи", "завести",
        "создай", "создать", "добавь", "добавить", "включи", "включить", "активируй",
        "set", "enable", "turn on", "switch on", "create", "add",
    )
    private val OTHER_VERBS = listOf("удали", "удалить", "delete", "remove", "перенеси", "измени")

    private val VERB_RE = Regex(
        "(?<![a-zа-я])(?:" +
            (OFF_VERBS + ON_VERBS + OTHER_VERBS).sortedByDescending { it.length }.joinToString("|") +
            ")(?:те)?(?![a-zа-я])",
    )
    private val PREVIOUS_RE = Regex(
        "(?<![a-zа-я])(?:этот|этого|тот|его|последний|предыдущий|this|that|it|last|previous)(?![a-zа-я])",
    )
    private val BARE_RE = Regex("^(?:отмени|выключи|отключи|убери)\\s+будильник\\s*(?:и|,|\\.)?\\s*$")
    private val QUESTION_RE = Regex("(?<![a-zа-я])(?:ли|какой|какие|когда|есть|is|what|when)(?![a-zа-я])")
    private val CLOCK_RE = Regex("""(?<![0-9:])(?:[01]?\d|2[0-3]):[0-5]\d(?![0-9])""")
    private val MINUTE_WORDS = mapOf(
        "пять" to 5, "десять" to 10, "пятнадцать" to 15, "двадцать" to 20,
        "тридцать" to 30, "сорок" to 40, "сорок пять" to 45, "пятьдесят" to 50,
    )
    private val SPOKEN_RE = Regex(
        """(?<![0-9])([01]?\d|2[0-3])\s*(?:час(?:а|ов)?|ч\.?|hours?)\s*""" +
            """(?:и\s*)?(?:([0-5]?\d|сорок пять|пятьдесят|пятнадцать|двадцать|тридцать|сорок|десять|пять)(?![0-9а-я])(?:\s*минут[аы]?)?)?""",
    )
    private val SPACED_RE = Regex(
        """(?<![a-zа-я])(?:на|в|at|for)\s+([01]?\d|2[0-3])[ .]([0-5]\d)(?![0-9])""",
    )
    private val HOUR_ONLY_RE = Regex(
        """(?<![a-zа-я])(?:на|в|at|for)\s+([01]?\d|2[0-3])(?![0-9:.])(?!\s*(?:мин|дн|раз|сек|min|day))""",
    )
}
