package ru.vox.core.data.goal

import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatterBuilder
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoField
import java.util.Locale

/**
 * Shared goal-state timestamp correlation for messengers, email, tasks, notes.
 *
 * UI adapters parse date/time cues next to the latest matching item and check
 * whether they fall inside the current task window
 * (`[taskStartedAt - tolerance .. now + tolerance]`), including minute-boundary
 * slack for `HH:mm` displays. Structured stores use epoch ms directly.
 */
object GoalTimestampVerifier {

    /** Default task-window half-width (±60s). */
    const val DEFAULT_TOLERANCE_MS = 60_000L

    /**
     * Extra slack when a UI clock shows whole minutes (`HH:mm`): a send at
     * 18:29:58 may display as `18:30`.
     */
    const val MINUTE_DISPLAY_SLACK_MS = 60_000L

    enum class CueKind {
        CLOCK,
        RELATIVE_NOW,
        DATE_HEADER,
        COMBINED,
        UNKNOWN,
    }

    data class ParsedUiTime(
        val instant: Instant?,
        val displayLabel: String,
        val kind: CueKind,
        val dateKnown: Boolean = true,
    )

    data class CorrelationResult(
        val matchesTaskWindow: Boolean,
        val latestMessageLabel: String?,
        val latestTimeLabel: String?,
        val latestParsed: ParsedUiTime?,
        val taskStartedAt: Instant,
        val windowStart: Instant,
        val windowEnd: Instant,
    ) {
        fun logSummary(
            beforeCount: Int,
            afterCount: Int,
            composerEmpty: Boolean,
        ): String {
            val time = latestParsed?.displayLabel ?: latestTimeLabel ?: "n/a"
            return "beforeCount=$beforeCount afterCount=$afterCount " +
                "latestMsgTime=$time matchesTaskWindow=$matchesTaskWindow " +
                "composerEmpty=$composerEmpty"
        }
    }

    /**
     * True when a structured item (`createdAtMs` / `updatedAtMs`) was written
     * inside the task window — for Vox Tasks, Notes, mail/SMS adapters with
     * epoch timestamps.
     */
    fun structuredItemWithinTaskWindow(
        itemCreatedOrUpdatedAtMs: Long,
        taskStartedAtMs: Long,
        nowMs: Long = System.currentTimeMillis(),
        toleranceMs: Long = DEFAULT_TOLERANCE_MS,
    ): Boolean {
        if (itemCreatedOrUpdatedAtMs <= 0L || taskStartedAtMs <= 0L) return false
        val windowStart = taskStartedAtMs - toleranceMs
        val windowEnd = nowMs + toleranceMs
        return itemCreatedOrUpdatedAtMs in windowStart..windowEnd
    }

    /**
     * Correlate the latest non-editable label matching [messageText] with
     * [taskStartedAt] using adjacent time/date cues in [nodeLabels].
     */
    fun correlateLatestMatchingMessage(
        nodeLabels: List<String?>,
        messageText: String,
        taskStartedAt: Instant,
        editableFlags: List<Boolean> = emptyList(),
        now: Instant = Instant.now(),
        zone: ZoneId = ZoneId.systemDefault(),
        toleranceMs: Long = DEFAULT_TOLERANCE_MS,
        neighborRadius: Int = 4,
    ): CorrelationResult {
        val windowStart = taskStartedAt.minusMillis(toleranceMs)
        val windowEnd = now.plusMillis(toleranceMs)
        val needle = normalizeNeedle(messageText)
        if (needle == null) {
            return CorrelationResult(
                matchesTaskWindow = false,
                latestMessageLabel = null,
                latestTimeLabel = null,
                latestParsed = null,
                taskStartedAt = taskStartedAt,
                windowStart = windowStart,
                windowEnd = windowEnd,
            )
        }

        var latestIndex = -1
        var latestLabel: String? = null
        for (index in nodeLabels.indices) {
            if (editableFlags.getOrNull(index) == true) continue
            val label = nodeLabels[index]?.trim().orEmpty()
            if (label.isEmpty()) continue
            if (!label.lowercase().contains(needle)) continue
            latestIndex = index
            latestLabel = label
        }

        if (latestIndex < 0) {
            return CorrelationResult(
                matchesTaskWindow = false,
                latestMessageLabel = null,
                latestTimeLabel = null,
                latestParsed = null,
                taskStartedAt = taskStartedAt,
                windowStart = windowStart,
                windowEnd = windowEnd,
            )
        }

        val nowZdt = ZonedDateTime.ofInstant(now, zone)
        val neighborLabels = collectNeighbors(nodeLabels, latestIndex, neighborRadius)
        val dateHint = neighborLabels.firstNotNullOfOrNull { parseDateHeader(it, nowZdt) }
        val timeCue = neighborLabels.firstNotNullOfOrNull { parseTimeCue(it, nowZdt, dateHint) }
            ?: parseTimeCue(latestLabel.orEmpty(), nowZdt, dateHint)

        val matches = timeCue != null &&
            instantWithinTaskWindow(
                itemInstant = timeCue.instant,
                taskStartedAt = taskStartedAt,
                now = now,
                toleranceMs = toleranceMs,
                allowMinuteDisplaySlack = timeCue.kind == CueKind.CLOCK ||
                    timeCue.kind == CueKind.COMBINED,
            )

        return CorrelationResult(
            matchesTaskWindow = matches,
            latestMessageLabel = latestLabel,
            latestTimeLabel = timeCue?.displayLabel,
            latestParsed = timeCue,
            taskStartedAt = taskStartedAt,
            windowStart = windowStart,
            windowEnd = windowEnd,
        )
    }

    /**
     * Whether [itemInstant] falls in `[taskStartedAt - tolerance, now + tolerance]`,
     * optionally expanding by one displayed minute for `HH:mm` rounding.
     */
    fun instantWithinTaskWindow(
        itemInstant: Instant?,
        taskStartedAt: Instant,
        now: Instant = Instant.now(),
        toleranceMs: Long = DEFAULT_TOLERANCE_MS,
        allowMinuteDisplaySlack: Boolean = false,
    ): Boolean {
        if (itemInstant == null) return false
        val slack = if (allowMinuteDisplaySlack) MINUTE_DISPLAY_SLACK_MS else 0L
        val windowStart = taskStartedAt.minusMillis(toleranceMs + slack)
        val windowEnd = now.plusMillis(toleranceMs + slack)
        return !itemInstant.isBefore(windowStart) && !itemInstant.isAfter(windowEnd)
    }

    /**
     * Extracts a clock time (`HH:mm`, `H:mm`, `h:mm am/pm`) embedded in a UI label
     * such as an alarm row `13:30, Однократно`. Returns normalized `HH:mm`.
     */
    fun extractClockTime(raw: String?): String? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        val m = EMBEDDED_CLOCK.find(text.lowercase(Locale.ROOT)) ?: return null
        var hour = m.groupValues[1].toInt()
        val minute = m.groupValues[2].toInt()
        val ampm = m.groupValues[3].replace(".", "")
        if (ampm.isNotEmpty() && hour in 1..12) {
            if (ampm.startsWith("p") && hour < 12) hour += 12
            if (ampm.startsWith("a") && hour == 12) hour = 0
        }
        return formatClockTime(hour, minute)
    }

    fun formatClockTime(hour: Int, minute: Int): String? {
        if (hour !in 0..23 || minute !in 0..59) return null
        return "%02d:%02d".format(Locale.ROOT, hour, minute)
    }

    private val EMBEDDED_CLOCK = Regex(
        """(?<![0-9:])([01]?\d|2[0-3]):([0-5]\d)(?![0-9]|:\d)(?:\s*([ap]\.?m\.?)(?![a-z]))?""",
    )

    fun parseTimeCue(
        raw: String,
        now: ZonedDateTime,
        dateHint: LocalDate? = null,
    ): ParsedUiTime? {
        val label = raw.trim()
        if (label.isEmpty() || label.length > 64) return null
        val lower = label.lowercase(Locale.ROOT).replace('ё', 'е')

        if (isRelativeNow(lower)) {
            return ParsedUiTime(
                instant = now.toInstant(),
                displayLabel = label,
                kind = CueKind.RELATIVE_NOW,
            )
        }

        val clock = parseClockTime(lower) ?: return null
        val date = dateHint ?: now.toLocalDate()
        val zdt = try {
            ZonedDateTime.of(date, clock, now.zone)
        } catch (_: DateTimeException) {
            return null
        }
        return ParsedUiTime(
            instant = zdt.toInstant(),
            displayLabel = label,
            kind = if (dateHint != null) CueKind.COMBINED else CueKind.CLOCK,
            dateKnown = dateHint != null,
        )
    }

    /**
     * Parse a date-only header (`сегодня`, `вчера`, `28 декабря`, `Dec 28`,
     * `28.12.2026`, …). Returns null when the label is not a date header.
     */
    fun parseDateHeader(raw: String, now: ZonedDateTime): LocalDate? {
        val label = raw.trim()
        if (label.isEmpty() || label.length > 48) return null
        val lower = label.lowercase(Locale.ROOT).replace('ё', 'е')

        when {
            lower == "сегодня" || lower == "today" -> return now.toLocalDate()
            lower == "вчера" || lower == "yesterday" -> return now.toLocalDate().minusDays(1)
            lower == "завтра" || lower == "tomorrow" -> return now.toLocalDate().plusDays(1)
        }

        parseNumericDate(lower, now.toLocalDate())?.let { return it }
        parseMonthNameDate(lower, now.toLocalDate(), Locale("ru"))?.let { return it }
        parseMonthNameDate(lower, now.toLocalDate(), Locale.ENGLISH)?.let { return it }
        return null
    }

    fun isRelativeNow(lower: String): Boolean {
        val h = lower.trim()
        return h == "только что" ||
            h == "сейчас" ||
            h == "just now" ||
            h == "now" ||
            h == "a moment ago" ||
            h == "момент назад"
    }

    private fun collectNeighbors(
        nodeLabels: List<String?>,
        center: Int,
        radius: Int,
    ): List<String> {
        val start = (center - radius).coerceAtLeast(0)
        val end = (center + radius).coerceAtMost(nodeLabels.lastIndex)
        // Prefer labels after the message (typical bubble timestamp to the right/below).
        val after = ArrayList<String>()
        for (i in (center + 1)..end) {
            val value = nodeLabels[i]?.trim().orEmpty()
            if (value.isNotEmpty()) after += value
        }
        val before = ArrayList<String>()
        for (i in start until center) {
            val value = nodeLabels[i]?.trim().orEmpty()
            if (value.isNotEmpty()) before += value
        }
        return after + before.asReversed()
    }

    private fun parseClockTime(lower: String): LocalTime? {
        // Prefer 12h h:mm am/pm before plain 24h so "6:30 pm" is not read as 06:30.
        val m12 = Regex(
            """(?:^|\s)(1[0-2]|0?[1-9]):([0-5]\d)\s*(a\.?m\.?|p\.?m\.?)(?:\s|$)""",
        ).find(lower)
        if (m12 != null) {
            var hour = m12.groupValues[1].toInt()
            val minute = m12.groupValues[2].toInt()
            val ampm = m12.groupValues[3].replace(".", "")
            if (ampm.startsWith("p") && hour < 12) hour += 12
            if (ampm.startsWith("a") && hour == 12) hour = 0
            return LocalTime.of(hour, minute)
        }
        // 24h H:mm / HH:mm, optional leading/trailing words (no am/pm suffix).
        val m24 = Regex("""(?:^|\s)([01]?\d|2[0-3]):([0-5]\d)(?:\s|$)""").find(lower)
        if (m24 != null) {
            val hour = m24.groupValues[1].toInt()
            val minute = m24.groupValues[2].toInt()
            return LocalTime.of(hour, minute)
        }
        return null
    }

    private fun parseNumericDate(lower: String, today: LocalDate): LocalDate? {
        // dd.MM.yyyy or dd.MM.yy
        val dotted = Regex("""^(\d{1,2})\.(\d{1,2})\.(\d{2,4})$""").matchEntire(lower)
        if (dotted != null) {
            val day = dotted.groupValues[1].toInt()
            val month = dotted.groupValues[2].toInt()
            var year = dotted.groupValues[3].toInt()
            if (year < 100) year += 2000
            return runCatching { LocalDate.of(year, month, day) }.getOrNull()
        }
        // dd.MM (assume current year; roll back if far in the future)
        val dottedShort = Regex("""^(\d{1,2})\.(\d{1,2})$""").matchEntire(lower)
        if (dottedShort != null) {
            val day = dottedShort.groupValues[1].toInt()
            val month = dottedShort.groupValues[2].toInt()
            return runCatching {
                var date = LocalDate.of(today.year, month, day)
                if (date.isAfter(today.plusDays(1))) {
                    date = date.minusYears(1)
                }
                date
            }.getOrNull()
        }
        return null
    }

    private fun parseMonthNameDate(
        lower: String,
        today: LocalDate,
        locale: Locale,
    ): LocalDate? {
        // "28 декабря" / "28 dec" / "december 28" / "28 декабря 2026"
        val patterns = listOf(
            DateTimeFormatterBuilder()
                .parseCaseInsensitive()
                .appendPattern("d MMMM uuuu")
                .toFormatter(locale),
            DateTimeFormatterBuilder()
                .parseCaseInsensitive()
                .appendPattern("d MMM uuuu")
                .toFormatter(locale),
            DateTimeFormatterBuilder()
                .parseCaseInsensitive()
                .appendPattern("d MMMM")
                .parseDefaulting(ChronoField.YEAR, today.year.toLong())
                .toFormatter(locale),
            DateTimeFormatterBuilder()
                .parseCaseInsensitive()
                .appendPattern("d MMM")
                .parseDefaulting(ChronoField.YEAR, today.year.toLong())
                .toFormatter(locale),
            DateTimeFormatterBuilder()
                .parseCaseInsensitive()
                .appendPattern("MMMM d uuuu")
                .toFormatter(locale),
            DateTimeFormatterBuilder()
                .parseCaseInsensitive()
                .appendPattern("MMM d uuuu")
                .toFormatter(locale),
            DateTimeFormatterBuilder()
                .parseCaseInsensitive()
                .appendPattern("MMMM d")
                .parseDefaulting(ChronoField.YEAR, today.year.toLong())
                .toFormatter(locale),
            DateTimeFormatterBuilder()
                .parseCaseInsensitive()
                .appendPattern("MMM d")
                .parseDefaulting(ChronoField.YEAR, today.year.toLong())
                .toFormatter(locale),
        )
        for (formatter in patterns) {
            try {
                val parsed = formatter.parse(lower)
                val date = LocalDate.from(parsed)
                if (date.isAfter(today.plusDays(1)) &&
                    !lower.contains(Regex("""\d{4}"""))
                ) {
                    return date.minusYears(1)
                }
                return date
            } catch (_: DateTimeParseException) {
                // try next
            } catch (_: DateTimeException) {
                // try next
            }
        }
        return null
    }

    private fun normalizeNeedle(messageText: String): String? {
        val trimmed = messageText.trim()
        if (trimmed.isEmpty()) return null
        val needle = if (trimmed.length <= 48) trimmed else trimmed.take(48)
        return needle.lowercase(Locale.ROOT)
    }
}
