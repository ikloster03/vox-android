package ru.vox.assistant.ui.chat

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import ru.vox.assistant.data.ChatTurn

/**
 * Pure helpers for Telegram-style chat list: date pills, sender grouping, time labels.
 * Kept free of Android / Compose so unit tests stay JVM-only.
 */
object ChatTimeline {

    sealed class Item {
        data class DateSeparator(
            val dayKey: String,
            val label: String,
        ) : Item()

        data class Message(
            val turn: ChatTurn,
            val isFirstInGroup: Boolean,
            val isLastInGroup: Boolean,
        ) : Item()
    }

    fun buildItems(
        turns: List<ChatTurn>,
        nowMillis: Long = System.currentTimeMillis(),
        locale: Locale = Locale.getDefault(),
        timeZone: TimeZone = TimeZone.getDefault(),
        todayLabel: String,
        yesterdayLabel: String,
    ): List<Item> {
        if (turns.isEmpty()) return emptyList()
        val out = ArrayList<Item>(turns.size + 4)
        var previousDayKey: String? = null
        var index = 0
        while (index < turns.size) {
            val turn = turns[index]
            val key = dayKey(turn.timestamp, timeZone)
            if (key != previousDayKey) {
                out += Item.DateSeparator(
                    dayKey = key,
                    label = formatDateLabel(
                        timestamp = turn.timestamp,
                        nowMillis = nowMillis,
                        locale = locale,
                        timeZone = timeZone,
                        todayLabel = todayLabel,
                        yesterdayLabel = yesterdayLabel,
                    ),
                )
                previousDayKey = key
            }
            val groupEnd = findGroupEnd(turns, index, timeZone)
            for (i in index..groupEnd) {
                out += Item.Message(
                    turn = turns[i],
                    isFirstInGroup = i == index,
                    isLastInGroup = i == groupEnd,
                )
            }
            index = groupEnd + 1
        }
        return out
    }

    fun formatTime(
        timestamp: Long,
        locale: Locale = Locale.getDefault(),
        timeZone: TimeZone = TimeZone.getDefault(),
    ): String {
        val formatter = SimpleDateFormat("HH:mm", locale).apply { this.timeZone = timeZone }
        return formatter.format(Date(timestamp))
    }

    fun formatDateLabel(
        timestamp: Long,
        nowMillis: Long = System.currentTimeMillis(),
        locale: Locale = Locale.getDefault(),
        timeZone: TimeZone = TimeZone.getDefault(),
        todayLabel: String,
        yesterdayLabel: String,
    ): String {
        val day = calendarAt(timestamp, timeZone)
        val today = calendarAt(nowMillis, timeZone)
        val yesterday = calendarAt(nowMillis, timeZone).apply { add(Calendar.DAY_OF_YEAR, -1) }
        return when {
            sameDay(day, today) -> todayLabel
            sameDay(day, yesterday) -> yesterdayLabel
            day.get(Calendar.YEAR) == today.get(Calendar.YEAR) -> {
                SimpleDateFormat("d MMMM", locale).apply { this.timeZone = timeZone }
                    .format(Date(timestamp))
            }
            else -> {
                SimpleDateFormat("d MMMM yyyy", locale).apply { this.timeZone = timeZone }
                    .format(Date(timestamp))
            }
        }
    }

    fun dayKey(timestamp: Long, timeZone: TimeZone = TimeZone.getDefault()): String {
        val cal = calendarAt(timestamp, timeZone)
        val y = cal.get(Calendar.YEAR)
        val m = cal.get(Calendar.MONTH) + 1
        val d = cal.get(Calendar.DAY_OF_MONTH)
        return "%04d-%02d-%02d".format(y, m, d)
    }

    private fun findGroupEnd(
        turns: List<ChatTurn>,
        start: Int,
        timeZone: TimeZone,
    ): Int {
        val role = turns[start].role
        val startDay = dayKey(turns[start].timestamp, timeZone)
        var end = start
        while (end + 1 < turns.size && turns[end + 1].role == role) {
            // Stay on the same calendar day so a date pill can still split long histories.
            if (dayKey(turns[end + 1].timestamp, timeZone) != startDay) break
            end++
        }
        return end
    }

    private fun calendarAt(millis: Long, timeZone: TimeZone): Calendar =
        Calendar.getInstance(timeZone).apply { timeInMillis = millis }

    private fun sameDay(a: Calendar, b: Calendar): Boolean =
        a.get(Calendar.YEAR) == b.get(Calendar.YEAR) &&
            a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
}
