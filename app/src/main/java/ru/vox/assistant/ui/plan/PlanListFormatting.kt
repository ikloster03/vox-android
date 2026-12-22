package ru.vox.assistant.ui.plan

import ru.vox.assistant.data.PlanTask
import ru.vox.assistant.data.PlanTaskStatus

/**
 * Pure helpers for compact Plan list rows (unit-testable without Compose).
 */
object PlanListFormatting {
    fun statusLabel(status: PlanTaskStatus): String = when (status) {
        PlanTaskStatus.IN_PROGRESS -> "Активна"
        PlanTaskStatus.PAUSED -> "На паузе"
        PlanTaskStatus.PLANNED -> "Запланировано"
        PlanTaskStatus.COMPLETED -> "Выполнено"
    }

    fun subtitle(task: PlanTask): String {
        val status = statusLabel(task.status)
        val step = task.lastCompletedStep?.trim()?.takeIf { it.isNotEmpty() }
        return if (step != null) "$status · $step" else status
    }

    fun rowContentDescription(task: PlanTask): String {
        val base = "${task.title}. ${subtitle(task)}"
        return if (task.details.isNotBlank()) "$base. ${task.details}" else base
    }

    fun isOpen(status: PlanTaskStatus): Boolean =
        status == PlanTaskStatus.IN_PROGRESS ||
            status == PlanTaskStatus.PAUSED ||
            status == PlanTaskStatus.PLANNED

    fun openTasks(tasks: List<PlanTask>): List<PlanTask> =
        tasks.filter { isOpen(it.status) }
            .sortedWith(
                compareByDescending<PlanTask> {
                    when (it.status) {
                        PlanTaskStatus.IN_PROGRESS -> 2
                        PlanTaskStatus.PAUSED -> 1
                        else -> 0
                    }
                }.thenByDescending { it.updatedAt },
            )

    fun completedTasks(tasks: List<PlanTask>): List<PlanTask> =
        tasks.filter { it.status == PlanTaskStatus.COMPLETED }
            .sortedByDescending { it.updatedAt }

    fun completedLinkLabel(count: Int): String =
        if (count > 0) "Выполненные · $count" else "Выполненные"
}
