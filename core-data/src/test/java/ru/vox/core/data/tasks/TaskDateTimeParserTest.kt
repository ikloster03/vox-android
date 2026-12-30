package ru.vox.core.data.tasks

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TaskDateTimeParserTest {
    private val zone = ZoneId.of("Europe/Moscow")
    private val now = ZonedDateTime.of(2024, 6, 15, 12, 0, 0, 0, zone)

    @Test
    fun parsesIsoLocalDateTime() {
        val ms = TaskDateTimeParser.parse("2024-06-16T09:30:00", zone, now)
        assertNotNull(ms)
        val zdt = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(ms!!), zone)
        assertEquals(16, zdt.dayOfMonth)
        assertEquals(9, zdt.hour)
        assertEquals(30, zdt.minute)
    }

    @Test
    fun parsesTomorrowNaturalRu() {
        val ms = TaskDateTimeParser.parse("завтра", zone, now)
        assertNotNull(ms)
        val zdt = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(ms!!), zone)
        assertEquals(16, zdt.dayOfMonth)
        assertEquals(9, zdt.hour)
    }

    @Test
    fun parsesTodayWithTime() {
        val ms = TaskDateTimeParser.parse("сегодня в 18:00", zone, now)
        assertNotNull(ms)
        val zdt = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(ms!!), zone)
        assertEquals(15, zdt.dayOfMonth)
        assertEquals(18, zdt.hour)
    }

    @Test
    fun blankReturnsNull() {
        assertNull(TaskDateTimeParser.parse("  ", zone, now))
        assertNull(TaskDateTimeParser.parse(null, zone, now))
    }
}
