package ru.vox.core.agent

import java.time.DayOfWeek
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Formats local date/time for the LLM system prompt and [BuiltinTools.GET_CURRENT_TIME].
 */
object CurrentTimeFormatter {

    private val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    private val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale("ru", "RU"))

    fun now(zoneId: ZoneId = ZoneId.systemDefault()): ZonedDateTime = ZonedDateTime.now(zoneId)

    fun formatForPrompt(now: ZonedDateTime = now()): String {
        val day = russianDayOfWeek(now.dayOfWeek)
        val date = now.format(DATE)
        val time = now.format(TIME)
        val zone = now.zone.id
        return "Сейчас: $day, $date, $time ($zone)."
    }

    fun formatForTool(now: ZonedDateTime = now()): String {
        val day = russianDayOfWeek(now.dayOfWeek)
        val date = now.format(DATE)
        val time = now.format(TIME)
        val zone = now.zone.id
        return "Сейчас $time, $day, $date. Часовой пояс: $zone."
    }

    fun russianDayOfWeek(day: DayOfWeek): String = when (day) {
        DayOfWeek.MONDAY -> "понедельник"
        DayOfWeek.TUESDAY -> "вторник"
        DayOfWeek.WEDNESDAY -> "среда"
        DayOfWeek.THURSDAY -> "четверг"
        DayOfWeek.FRIDAY -> "пятница"
        DayOfWeek.SATURDAY -> "суббота"
        DayOfWeek.SUNDAY -> "воскресенье"
    }
}
