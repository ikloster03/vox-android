package ru.vox.core.data.tasks

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object TaskShareFormatter {
    fun formatTask(task: VoxTask, timeZone: TimeZone = TimeZone.getDefault()): String {
        val lines = mutableListOf<String>()
        val status = if (task.isCompleted) "[✓]" else "[ ]"
        lines += "$status ${task.title}"
        task.description?.takeIf { it.isNotBlank() }?.let { lines += it.trim() }
        task.projectName?.takeIf { it.isNotBlank() }?.let { lines += "Project: $it" }
        task.startTimeMs?.let { lines += "Start: ${formatMs(it, timeZone)}" }
        task.endTimeMs?.let { lines += "End: ${formatMs(it, timeZone)}" }
        task.deadlineMs?.let { lines += "Deadline: ${formatMs(it, timeZone)}" }
        return lines.joinToString("\n")
    }

    fun formatList(
        tasks: List<VoxTask>,
        heading: String? = null,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): String {
        val body = if (tasks.isEmpty()) {
            "(empty)"
        } else {
            tasks.joinToString("\n\n") { formatTask(it, timeZone) }
        }
        val head = heading?.takeIf { it.isNotBlank() }
        return if (head != null) "$head\n\n$body" else body
    }

    private fun formatMs(ms: Long, timeZone: TimeZone): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        fmt.timeZone = timeZone
        return fmt.format(Date(ms))
    }
}
