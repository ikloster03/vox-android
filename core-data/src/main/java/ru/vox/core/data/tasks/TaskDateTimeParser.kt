package ru.vox.core.data.tasks

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

/**
 * Parses ISO-8601 and simple natural RU/EN local date-time phrases into epoch millis.
 */
object TaskDateTimeParser {
    private val ISO_LOCAL = DateTimeFormatter.ISO_LOCAL_DATE_TIME
    private val ISO_DATE = DateTimeFormatter.ISO_LOCAL_DATE
    private val SLASH_DT = DateTimeFormatter.ofPattern("dd.MM.yyyy[ HH:mm]")
    private val SLASH_DT_EN = DateTimeFormatter.ofPattern("yyyy-MM-dd[ HH:mm]")

    fun parse(
        raw: String?,
        zoneId: ZoneId = ZoneId.systemDefault(),
        now: ZonedDateTime = ZonedDateTime.now(zoneId),
    ): Long? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null

        parseInstant(text)?.let { return it }
        parseIsoLocal(text, zoneId)?.let { return it }
        parsePattern(text, SLASH_DT, zoneId)?.let { return it }
        parsePattern(text, SLASH_DT_EN, zoneId)?.let { return it }
        parseNatural(text.lowercase(Locale.ROOT), zoneId, now)?.let { return it }
        return null
    }

    private fun parseInstant(text: String): Long? {
        return try {
            Instant.parse(text).toEpochMilli()
        } catch (_: DateTimeParseException) {
            // try offset date-time without converting failure
            try {
                ZonedDateTime.parse(text).toInstant().toEpochMilli()
            } catch (_: DateTimeParseException) {
                null
            }
        }
    }

    private fun parseIsoLocal(text: String, zoneId: ZoneId): Long? {
        return try {
            LocalDateTime.parse(text, ISO_LOCAL).atZone(zoneId).toInstant().toEpochMilli()
        } catch (_: DateTimeParseException) {
            try {
                LocalDate.parse(text, ISO_DATE).atStartOfDay(zoneId).toInstant().toEpochMilli()
            } catch (_: DateTimeParseException) {
                null
            }
        }
    }

    private fun parsePattern(text: String, formatter: DateTimeFormatter, zoneId: ZoneId): Long? {
        return try {
            val dt = LocalDateTime.parse(text, formatter)
            dt.atZone(zoneId).toInstant().toEpochMilli()
        } catch (_: DateTimeParseException) {
            try {
                LocalDate.parse(text, formatter).atStartOfDay(zoneId).toInstant().toEpochMilli()
            } catch (_: DateTimeParseException) {
                null
            }
        }
    }

    private fun parseNatural(text: String, zoneId: ZoneId, now: ZonedDateTime): Long? {
        val today = now.toLocalDate()
        when (text) {
            "сегодня", "today" -> return today.atTime(9, 0).atZone(zoneId).toInstant().toEpochMilli()
            "завтра", "tomorrow" ->
                return today.plusDays(1).atTime(9, 0).atZone(zoneId).toInstant().toEpochMilli()
            "послезавтра" ->
                return today.plusDays(2).atTime(9, 0).atZone(zoneId).toInstant().toEpochMilli()
        }

        val timeMatch = Regex("""^(?:в\s+)?(\d{1,2})[:.](\d{2})$""").find(text)
        if (timeMatch != null) {
            val h = timeMatch.groupValues[1].toInt()
            val m = timeMatch.groupValues[2].toInt()
            if (h in 0..23 && m in 0..59) {
                var candidate = today.atTime(LocalTime.of(h, m)).atZone(zoneId)
                if (candidate.isBefore(now)) candidate = candidate.plusDays(1)
                return candidate.toInstant().toEpochMilli()
            }
        }

        val dayTime = Regex(
            """^(сегодня|завтра|today|tomorrow)\s+(?:в\s+)?(\d{1,2})[:.](\d{2})$""",
        ).find(text)
        if (dayTime != null) {
            val day = when (dayTime.groupValues[1]) {
                "завтра", "tomorrow" -> today.plusDays(1)
                else -> today
            }
            val h = dayTime.groupValues[2].toInt()
            val m = dayTime.groupValues[3].toInt()
            if (h in 0..23 && m in 0..59) {
                return day.atTime(h, m).atZone(zoneId).toInstant().toEpochMilli()
            }
        }
        return null
    }
}
