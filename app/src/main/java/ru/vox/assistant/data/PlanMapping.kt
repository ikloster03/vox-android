package ru.vox.assistant.data

import vox.domain.PlanStatus
import vox.domain.TaskId
import vox.domain.TaskState

internal fun PlanTask.toDomain() = TaskState(TaskId(id), PlanStatus.valueOf(status.name))

internal fun PlanStatus.toStorage() = PlanTaskStatus.valueOf(name)

internal fun PlanTask.withState(state: TaskState): PlanTask {
    require(state.id.value == id)
    return copy(status = state.status.toStorage())
}
