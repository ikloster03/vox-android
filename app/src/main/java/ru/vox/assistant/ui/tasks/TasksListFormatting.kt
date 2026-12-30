package ru.vox.assistant.ui.tasks

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import ru.vox.core.data.tasks.VoxTask

object TasksListFormatting {
    fun subtitle(task: VoxTask, strings: (Int) -> String): String {
        val parts = mutableListOf<String>()
        task.projectName?.takeIf { it.isNotBlank() }?.let { parts += it }
        task.deadlineMs?.let {
            parts += strings(ru.vox.assistant.R.string.tasks_meta_deadline)
                .format(formatShort(it))
        }
        if (task.deadlineMs == null) {
            val range = formatRange(task.startTimeMs, task.endTimeMs)
            if (range != null) parts += range
        }
        return parts.joinToString(" · ")
    }

    fun rowContentDescription(task: VoxTask, strings: (Int) -> String): String {
        val state = if (task.isCompleted) {
            strings(ru.vox.assistant.R.string.tasks_state_completed)
        } else {
            strings(ru.vox.assistant.R.string.tasks_state_active)
        }
        val meta = subtitle(task, strings)
        return if (meta.isBlank()) {
            "${task.title}. $state"
        } else {
            "${task.title}. $state. $meta"
        }
    }

    fun formatShort(ms: Long): String {
        val fmt = SimpleDateFormat("dd.MM HH:mm", Locale.getDefault())
        fmt.timeZone = TimeZone.getDefault()
        return fmt.format(Date(ms))
    }

    /** Editable form accepted by [ru.vox.core.data.tasks.TaskDateTimeParser]. */
    fun formatEditable(ms: Long): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        fmt.timeZone = TimeZone.getDefault()
        return fmt.format(Date(ms))
    }

    private fun formatRange(start: Long?, end: Long?): String? {
        if (start == null && end == null) return null
        return when {
            start != null && end != null -> "${formatShort(start)}–${formatShort(end)}"
            start != null -> formatShort(start)
            else -> formatShort(end!!)
        }
    }
}
