package ru.vox.core.agent

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CurrentTimeFormatterTest {

    @Test
    fun formatForPrompt_andTool_useProvidedInstant() {
        val morning = ZonedDateTime.of(2026, 4, 18, 11, 38, 0, 0, ZoneId.of("Europe/Moscow"))
        val noon = ZonedDateTime.of(2026, 4, 18, 12, 31, 0, 0, ZoneId.of("Europe/Moscow"))
        assertTrue(CurrentTimeFormatter.formatForPrompt(morning).contains("11:38"))
        assertTrue(CurrentTimeFormatter.formatForTool(noon).contains("12:31"))
        assertFalse(CurrentTimeFormatter.formatForPrompt(noon).contains("11:38"))
    }

    @Test
    fun russianDayOfWeek_matches() {
        assertEquals(
            "суббота",
            CurrentTimeFormatter.russianDayOfWeek(
                ZonedDateTime.of(2026, 4, 18, 12, 0, 0, 0, ZoneId.of("UTC")).dayOfWeek,
            ),
        )
    }
}
