package ru.vox.core.data.goal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class GoalTimestampVerifierTest {

    private val zone: ZoneId = ZoneId.of("Europe/Moscow")

    @Test
    fun virtualizedList_sameCount_freshClock_matchesTaskWindow() {
        // Old duplicate scrolled off; on-screen match shows current HH:mm.
        val taskStarted = ZonedDateTime.of(2026, 12, 28, 18, 29, 10, 0, zone).toInstant()
        val now = ZonedDateTime.of(2026, 12, 28, 18, 29, 40, 0, zone).toInstant()
        val labels = listOf(
            "Мама",
            "Я тебя люблю",
            "18:29",
            "Сообщение",
            "Прикрепить медиа",
        )
        val flags = listOf(false, false, false, true, false)
        val result = GoalTimestampVerifier.correlateLatestMatchingMessage(
            nodeLabels = labels,
            messageText = "Я тебя люблю",
            taskStartedAt = taskStarted,
            editableFlags = flags,
            now = now,
            zone = zone,
        )
        assertTrue(result.matchesTaskWindow)
        assertEquals("18:29", result.latestTimeLabel)
        assertTrue(
            result.logSummary(beforeCount = 1, afterCount = 1, composerEmpty = true)
                .contains("matchesTaskWindow=true"),
        )
    }

    @Test
    fun staleMessage_twoHoursEarlier_rejected() {
        val taskStarted = ZonedDateTime.of(2026, 12, 28, 18, 29, 0, 0, zone).toInstant()
        val now = ZonedDateTime.of(2026, 12, 28, 18, 30, 0, 0, zone).toInstant()
        val labels = listOf(
            "Я тебя люблю",
            "16:22",
            "Сообщение",
        )
        val result = GoalTimestampVerifier.correlateLatestMatchingMessage(
            nodeLabels = labels,
            messageText = "Я тебя люблю",
            taskStartedAt = taskStarted,
            editableFlags = listOf(false, false, true),
            now = now,
            zone = zone,
        )
        assertFalse(result.matchesTaskWindow)
        assertEquals("16:22", result.latestTimeLabel)
    }

    @Test
    fun staleMessage_yesterdayHeader_rejected() {
        val taskStarted = ZonedDateTime.of(2026, 12, 28, 18, 29, 0, 0, zone).toInstant()
        val now = ZonedDateTime.of(2026, 12, 28, 18, 30, 0, 0, zone).toInstant()
        val labels = listOf(
            "Вчера",
            "Я тебя люблю",
            "14:22",
            "Сообщение",
        )
        val result = GoalTimestampVerifier.correlateLatestMatchingMessage(
            nodeLabels = labels,
            messageText = "Я тебя люблю",
            taskStartedAt = taskStarted,
            editableFlags = listOf(false, false, false, true),
            now = now,
            zone = zone,
        )
        assertFalse(result.matchesTaskWindow)
        assertNotNull(result.latestParsed)
    }

    @Test
    fun minuteBoundaryRollover_taskAt185958_display1830_matches() {
        val taskStarted = ZonedDateTime.of(2026, 12, 28, 18, 29, 58, 0, zone).toInstant()
        val now = ZonedDateTime.of(2026, 12, 28, 18, 30, 5, 0, zone).toInstant()
        val labels = listOf("Я тебя люблю", "18:30", "Сообщение")
        val result = GoalTimestampVerifier.correlateLatestMatchingMessage(
            nodeLabels = labels,
            messageText = "Я тебя люблю",
            taskStartedAt = taskStarted,
            editableFlags = listOf(false, false, true),
            now = now,
            zone = zone,
        )
        assertTrue(result.matchesTaskWindow)
    }

    @Test
    fun relativeNow_matchesTaskWindow() {
        val nowZdt = ZonedDateTime.of(2026, 12, 28, 18, 29, 20, 0, zone)
        val taskStarted = nowZdt.minusSeconds(5).toInstant()
        val labels = listOf("привет", "только что", "Сообщение")
        val result = GoalTimestampVerifier.correlateLatestMatchingMessage(
            nodeLabels = labels,
            messageText = "привет",
            taskStartedAt = taskStarted,
            editableFlags = listOf(false, false, true),
            now = nowZdt.toInstant(),
            zone = zone,
        )
        assertTrue(result.matchesTaskWindow)
        assertEquals(GoalTimestampVerifier.CueKind.RELATIVE_NOW, result.latestParsed?.kind)
    }

    @Test
    fun structuredStore_freshItemPasses_staleRejected() {
        val taskStartedAtMs = 1_000_000L
        val nowMs = taskStartedAtMs + 5_000L
        assertTrue(
            GoalTimestampVerifier.structuredItemWithinTaskWindow(
                itemCreatedOrUpdatedAtMs = taskStartedAtMs + 1_000L,
                taskStartedAtMs = taskStartedAtMs,
                nowMs = nowMs,
            ),
        )
        assertTrue(
            GoalTimestampVerifier.structuredItemWithinTaskWindow(
                itemCreatedOrUpdatedAtMs = taskStartedAtMs - 30_000L,
                taskStartedAtMs = taskStartedAtMs,
                nowMs = nowMs,
            ),
        )
        assertFalse(
            GoalTimestampVerifier.structuredItemWithinTaskWindow(
                itemCreatedOrUpdatedAtMs = taskStartedAtMs - 120_000L,
                taskStartedAtMs = taskStartedAtMs,
                nowMs = nowMs,
            ),
        )
        assertFalse(
            GoalTimestampVerifier.structuredItemWithinTaskWindow(
                itemCreatedOrUpdatedAtMs = 0L,
                taskStartedAtMs = taskStartedAtMs,
                nowMs = nowMs,
            ),
        )
    }

    @Test
    fun parseDateHeader_ruEnAndNumeric() {
        val now = ZonedDateTime.of(2026, 12, 28, 12, 0, 0, 0, zone)
        assertEquals(LocalDate.of(2026, 12, 28), GoalTimestampVerifier.parseDateHeader("сегодня", now))
        assertEquals(LocalDate.of(2026, 12, 27), GoalTimestampVerifier.parseDateHeader("Вчера", now))
        assertEquals(LocalDate.of(2026, 12, 28), GoalTimestampVerifier.parseDateHeader("28 декабря", now))
        assertEquals(LocalDate.of(2026, 12, 28), GoalTimestampVerifier.parseDateHeader("Dec 28", now))
        assertEquals(LocalDate.of(2026, 12, 28), GoalTimestampVerifier.parseDateHeader("28.12.2026", now))
    }

    @Test
    fun parseTimeCue_ampm() {
        val now = ZonedDateTime.of(2026, 12, 28, 12, 0, 0, 0, zone)
        val parsed = GoalTimestampVerifier.parseTimeCue("6:30 pm", now)
        assertNotNull(parsed)
        assertEquals(LocalTime.of(18, 30), parsed!!.instant!!.atZone(zone).toLocalTime())
    }

    @Test
    fun instantWithinTaskWindow_nullRejected() {
        val start = Instant.parse("2026-12-28T15:29:00Z")
        assertFalse(
            GoalTimestampVerifier.instantWithinTaskWindow(
                itemInstant = null,
                taskStartedAt = start,
                now = start.plusSeconds(10),
            ),
        )
    }
}
