package ru.vox.assistant.ui.tasks

import ru.vox.core.data.tasks.OptionalLong
import ru.vox.core.data.tasks.OptionalProjectRef
import ru.vox.core.data.tasks.OptionalString
import ru.vox.core.data.tasks.TaskDateTimeParser
import ru.vox.core.data.tasks.TaskPatch
import ru.vox.core.data.tasks.VoxTask

/** Pure helpers for the Todoist-style task detail bottom sheet. */
object VoxTaskDetailLogic {
    data class Draft(
        val title: String = "",
        val description: String = "",
        val showDescription: Boolean = false,
        val projectId: Long? = null,
        val startText: String = "",
        val endText: String = "",
        val deadlineText: String = "",
        val isCompleted: Boolean = false,
    )

    fun draftFrom(task: VoxTask): Draft = Draft(
        title = task.title,
        description = task.description.orEmpty(),
        showDescription = !task.description.isNullOrBlank(),
        projectId = task.projectId,
        startText = task.startTimeMs?.let { TasksListFormatting.formatEditable(it) }.orEmpty(),
        endText = task.endTimeMs?.let { TasksListFormatting.formatEditable(it) }.orEmpty(),
        deadlineText = task.deadlineMs?.let { TasksListFormatting.formatEditable(it) }.orEmpty(),
        isCompleted = task.isCompleted,
    )

    fun buildPatch(
        original: VoxTask,
        draft: Draft,
    ): TaskPatch? {
        val title = draft.title.trim()
        if (title.isEmpty()) return null
        return TaskPatch(
            title = title.takeIf { it != original.title },
            description = OptionalString(draft.description.trim().ifBlank { null }),
            project = OptionalProjectRef(draft.projectId),
            startTimeMs = OptionalLong(TaskDateTimeParser.parse(draft.startText)),
            endTimeMs = OptionalLong(TaskDateTimeParser.parse(draft.endText)),
            deadlineMs = OptionalLong(TaskDateTimeParser.parse(draft.deadlineText)),
            isCompleted = draft.isCompleted.takeIf { it != original.isCompleted },
        )
    }

    fun canSave(draft: Draft): Boolean = draft.title.trim().isNotEmpty()
}
