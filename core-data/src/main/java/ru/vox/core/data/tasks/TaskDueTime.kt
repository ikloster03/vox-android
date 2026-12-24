package ru.vox.core.data.tasks

import java.time.Instant
import java.time.ZoneId

/** Local calendar-day helpers for task due filters. */
object TaskDueTime {
    fun startOfLocalDayMs(nowMs: Long, zoneId: ZoneId = ZoneId.systemDefault()): Long {
        val date = Instant.ofEpochMilli(nowMs).atZone(zoneId).toLocalDate()
        return date.atStartOfDay(zoneId).toInstant().toEpochMilli()
    }

    /** Exclusive end: start of the next local day. */
    fun startOfNextLocalDayMs(nowMs: Long, zoneId: ZoneId = ZoneId.systemDefault()): Long {
        val date = Instant.ofEpochMilli(nowMs).atZone(zoneId).toLocalDate()
        return date.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
    }

    fun isSameLocalDay(aMs: Long, bMs: Long, zoneId: ZoneId = ZoneId.systemDefault()): Boolean {
        val a = Instant.ofEpochMilli(aMs).atZone(zoneId).toLocalDate()
        val b = Instant.ofEpochMilli(bMs).atZone(zoneId).toLocalDate()
        return a == b
    }

    fun matchesDue(task: VoxTask, due: TaskDueFilter, nowMs: Long): Boolean {
        val deadline = task.deadlineMs
        return when (due) {
            TaskDueFilter.ANY -> true
            TaskDueFilter.HAS_DEADLINE -> deadline != null
            TaskDueFilter.NO_DEADLINE -> deadline == null
            TaskDueFilter.OVERDUE -> deadline != null && deadline < nowMs && !task.isCompleted
            TaskDueFilter.DUE_TODAY -> deadline != null && isSameLocalDay(deadline, nowMs)
            TaskDueFilter.UPCOMING -> {
                deadline != null && deadline >= startOfNextLocalDayMs(nowMs)
            }
            TaskDueFilter.DUE_THIS_WEEK -> {
                if (deadline == null) false
                else {
                    val weekEnd = nowMs + 7L * 24 * 60 * 60 * 1000
                    deadline in nowMs..weekEnd
                }
            }
        }
    }
}
