package ru.vox.assistant.ui.plan

import ru.vox.assistant.R
import ru.vox.assistant.data.PlanTask
import ru.vox.assistant.data.PlanTaskStatus

/**
 * Pure helpers for compact Plan list rows (unit-testable without Compose).
 * [strings] resolves Android string resource ids so labels stay locale-aware.
 */
object PlanListFormatting {
    fun statusLabel(status: PlanTaskStatus, strings: (Int) -> String): String = when (status) {
        PlanTaskStatus.IN_PROGRESS -> strings(R.string.plan_status_in_progress)
        PlanTaskStatus.PAUSED -> strings(R.string.plan_status_paused)
        PlanTaskStatus.PLANNED -> strings(R.string.plan_status_planned)
        PlanTaskStatus.COMPLETED -> strings(R.string.plan_status_completed)
        PlanTaskStatus.CANCELLED -> strings(R.string.plan_status_cancelled)
    }

    fun subtitle(task: PlanTask, strings: (Int) -> String): String {
        val status = statusLabel(task.status, strings)
        val step = task.lastCompletedStep?.trim()?.takeIf { it.isNotEmpty() }
        return if (step != null) "$status · $step" else status
    }

    fun rowContentDescription(task: PlanTask, strings: (Int) -> String): String {
        val base = "${task.title}. ${subtitle(task, strings)}"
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
        tasks.filter {
            it.status == PlanTaskStatus.COMPLETED || it.status == PlanTaskStatus.CANCELLED
        }
            .sortedByDescending { it.updatedAt }

    fun completedLinkLabel(count: Int, strings: (Int) -> String): String {
        val done = strings(R.string.plan_section_done)
        return if (count > 0) "$done · $count" else done
    }
}
