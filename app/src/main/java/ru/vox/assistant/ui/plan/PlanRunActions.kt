package ru.vox.assistant.ui.plan

import ru.vox.assistant.data.PlanTask
import ru.vox.assistant.data.PlanTaskStatus
import ru.vox.core.agent.ActionRunSnapshot
import ru.vox.core.agent.ActionRunState

/**
 * Resume / Stop visibility derived from the live tracker snapshot.
 * Compose must collect [ActionRunSnapshot]; repository status alone is stale.
 */
object PlanRunActions {
    fun liveRunningTaskId(snapshot: ActionRunSnapshot): String? =
        snapshot.planTaskId?.takeIf {
            snapshot.state == ActionRunState.RUNNING && it.isNotBlank()
        }

    fun canResume(task: PlanTask, liveRunningTaskId: String?): Boolean {
        if (liveRunningTaskId == task.id) return false
        return task.status == PlanTaskStatus.PAUSED ||
            task.status == PlanTaskStatus.PLANNED ||
            task.status == PlanTaskStatus.IN_PROGRESS
    }

    fun canStop(task: PlanTask, liveRunningTaskId: String?): Boolean =
        liveRunningTaskId == task.id && task.status == PlanTaskStatus.IN_PROGRESS
}
