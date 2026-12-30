package ru.vox.assistant.ui.components

import ru.vox.assistant.data.MemoryFactCategory
import ru.vox.core.data.tasks.TaskDateTimeParser

/**
 * Pure helpers for Quick-Add sheet state / submission across Tasks, Memory, and Plan.
 * Kept UI-free so unit tests do not need Compose.
 */
object VoxQuickAddLogic {
    const val CHIP_DESCRIPTION = "description"
    const val CHIP_PROJECT = "project"
    const val CHIP_DATE = "date"
    const val CHIP_CATEGORY = "category"
    const val CHIP_DETAILS = "details"
    const val CHIP_NOTE = "note"

    fun canSubmit(primaryText: String): Boolean = primaryText.trim().isNotEmpty()

    fun normalizedTitle(primaryText: String): String = primaryText.trim()

    fun normalizedOptional(text: String?): String? =
        text?.trim()?.takeIf { it.isNotEmpty() }

    data class TaskQuickAddDraft(
        val title: String = "",
        val description: String = "",
        val showDescription: Boolean = false,
        val projectId: Long? = null,
        val projectLabel: String = "",
        val startText: String = "",
        val endText: String = "",
        val deadlineText: String = "",
        val showDates: Boolean = false,
    )

    data class TaskQuickAddPayload(
        val title: String,
        val description: String?,
        val projectId: Long?,
        val startTimeMs: Long?,
        val endTimeMs: Long?,
        val deadlineMs: Long?,
    )

    fun buildTaskPayload(
        draft: TaskQuickAddDraft,
    ): TaskQuickAddPayload? {
        if (!canSubmit(draft.title)) return null
        return TaskQuickAddPayload(
            title = normalizedTitle(draft.title),
            description = normalizedOptional(draft.description),
            projectId = draft.projectId,
            startTimeMs = TaskDateTimeParser.parse(draft.startText),
            endTimeMs = TaskDateTimeParser.parse(draft.endText),
            deadlineMs = TaskDateTimeParser.parse(draft.deadlineText),
        )
    }

    data class MemoryQuickAddDraft(
        val text: String = "",
        val category: MemoryFactCategory = MemoryFactCategory.OTHER,
        val showCategory: Boolean = false,
    )

    data class MemoryQuickAddPayload(
        val text: String,
        val category: MemoryFactCategory,
    )

    fun buildMemoryPayload(draft: MemoryQuickAddDraft): MemoryQuickAddPayload? {
        if (!canSubmit(draft.text)) return null
        return MemoryQuickAddPayload(
            text = normalizedTitle(draft.text),
            category = draft.category,
        )
    }

    data class PlanQuickAddDraft(
        val title: String = "",
        val details: String = "",
        val scheduledNote: String = "",
        val showDetails: Boolean = false,
        val showNote: Boolean = false,
    )

    data class PlanQuickAddPayload(
        val title: String,
        val details: String,
        val scheduledNote: String?,
    )

    fun buildPlanPayload(draft: PlanQuickAddDraft): PlanQuickAddPayload? {
        val title = normalizedTitle(draft.title)
        val details = draft.details.trim()
        if (title.isEmpty() && details.isEmpty()) return null
        return PlanQuickAddPayload(
            title = title.ifBlank { details.take(80) },
            details = details,
            scheduledNote = normalizedOptional(draft.scheduledNote),
        )
    }
}
