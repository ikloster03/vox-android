package ru.vox.assistant.ui.chat

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.assistant.data.ChatMemoryStore
import ru.vox.assistant.data.ChatTurn

class ChatTimelineTest {

    private val tz: TimeZone = TimeZone.getTimeZone("UTC")
    private val locale = Locale.US
    private val todayLabel = "Today"
    private val yesterdayLabel = "Yesterday"

    @Test
    fun buildItems_insertsDateSeparatorAndGroupsSameSender() {
        val day1 = millis(2026, Calendar.DECEMBER, 21, 10, 0)
        val day1Later = millis(2026, Calendar.DECEMBER, 21, 11, 0)
        val day2 = millis(2026, Calendar.DECEMBER, 22, 9, 0)
        val turns = listOf(
            turn("u1", ChatMemoryStore.ROLE_USER, "hi", day1),
            turn("u2", ChatMemoryStore.ROLE_USER, "again", day1Later),
            turn("a1", ChatMemoryStore.ROLE_ASSISTANT, "hello", day1Later + 1_000),
            turn("u3", ChatMemoryStore.ROLE_USER, "next day", day2),
        )

        val items = ChatTimeline.buildItems(
            turns = turns,
            nowMillis = millis(2026, Calendar.DECEMBER, 22, 12, 0),
            locale = Locale("ru", "RU"),
            timeZone = tz,
            todayLabel = "Сегодня",
            yesterdayLabel = "Вчера",
        )

        assertTrue(items[0] is ChatTimeline.Item.DateSeparator)
        val firstGroup = items.filterIsInstance<ChatTimeline.Item.Message>().take(2)
        assertEquals(2, firstGroup.size)
        assertTrue(firstGroup[0].isFirstInGroup)
        assertTrue(!firstGroup[0].isLastInGroup)
        assertTrue(firstGroup[1].isLastInGroup)

        val dateCount = items.count { it is ChatTimeline.Item.DateSeparator }
        assertEquals(2, dateCount)
    }

    @Test
    fun formatTime_usesHourMinute() {
        val ts = millis(2026, Calendar.DECEMBER, 22, 15, 26)
        assertEquals("15:26", ChatTimeline.formatTime(ts, locale, tz))
    }

    @Test
    fun formatDateLabel_todayYesterdayAndFull() {
        val now = millis(2026, Calendar.DECEMBER, 22, 12, 0)
        val today = millis(2026, Calendar.DECEMBER, 22, 8, 0)
        val yesterday = millis(2026, Calendar.DECEMBER, 21, 8, 0)
        val earlier = millis(2025, Calendar.JANUARY, 5, 8, 0)

        assertEquals(
            "Сегодня",
            ChatTimeline.formatDateLabel(
                timestamp = today,
                nowMillis = now,
                locale = Locale("ru", "RU"),
                timeZone = tz,
                todayLabel = "Сегодня",
                yesterdayLabel = "Вчера",
            ),
        )
        assertEquals(
            "Вчера",
            ChatTimeline.formatDateLabel(
                timestamp = yesterday,
                nowMillis = now,
                locale = Locale("ru", "RU"),
                timeZone = tz,
                todayLabel = "Сегодня",
                yesterdayLabel = "Вчера",
            ),
        )
        val label = ChatTimeline.formatDateLabel(
            timestamp = earlier,
            nowMillis = now,
            locale = Locale("ru", "RU"),
            timeZone = tz,
            todayLabel = todayLabel,
            yesterdayLabel = yesterdayLabel,
        )
        assertTrue(label.contains("2025"))
    }

    private fun turn(id: String, role: String, text: String, ts: Long) = ChatTurn(
        id = id,
        role = role,
        text = text,
        timestamp = ts,
    )

    private fun millis(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long {
        val cal = Calendar.getInstance(tz)
        cal.clear()
        cal.set(year, month, day, hour, minute, 0)
        return cal.timeInMillis
    }
}
