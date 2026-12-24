package ru.vox.core.data.tasks

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskDueTimeTest {
    private val zone = ZoneId.systemDefault()
    private val now = ZonedDateTime.of(2026, 12, 24, 15, 0, 0, 0, zone)
        .toInstant()
        .toEpochMilli()

    @Test
    fun dueToday_andUpcoming() {
        val todayMs = TaskDueTime.startOfLocalDayMs(now, zone) + 10 * 3_600_000
        val tomorrowMs = TaskDueTime.startOfNextLocalDayMs(now, zone) + 3_600_000
        val taskToday = sample(deadlineMs = todayMs)
        val taskUpcoming = sample(deadlineMs = tomorrowMs)
        val taskNone = sample(deadlineMs = null)

        assertTrue(TaskDueTime.matchesDue(taskToday, TaskDueFilter.DUE_TODAY, now))
        assertFalse(TaskDueTime.matchesDue(taskUpcoming, TaskDueFilter.DUE_TODAY, now))
        assertTrue(TaskDueTime.matchesDue(taskUpcoming, TaskDueFilter.UPCOMING, now))
        assertFalse(TaskDueTime.matchesDue(taskToday, TaskDueFilter.UPCOMING, now))
        assertFalse(TaskDueTime.matchesDue(taskNone, TaskDueFilter.UPCOMING, now))
    }

    private fun sample(deadlineMs: Long?) = VoxTask(
        id = 1L,
        title = "t",
        deadlineMs = deadlineMs,
        createdAtMs = now,
        updatedAtMs = now,
    )
}
