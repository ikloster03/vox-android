package vox.domain

/** The generation is unique within a coordinator. Neither it nor confirmation is persisted. */
data class PlanRun(val task: TaskId, val generation: Long)

enum class PlanEvent { START, ASK, VERIFIED, INTERRUPT, STOP }

data class PlanExecution(
    val task: TaskState,
    val run: PlanRun? = null,
    val awaitingInput: Boolean = false,
) {
    /** Null denotes a rejected event. Restarted IN_PROGRESS rows initially have no owner. */
    fun transition(owner: PlanRun, event: PlanEvent): PlanExecution? {
        if (owner.task != task.id) return null
        if (event == PlanEvent.START) {
            if (!task.status.unfinished || (run != null && owner.generation <= run.generation)) return null
            return PlanExecution(TaskState(task.id, PlanStatus.IN_PROGRESS), owner)
        }
        if (run != owner) return null
        if (event == PlanEvent.STOP && task.status == PlanStatus.PAUSED) {
            return finish(PlanStatus.CANCELLED)
        }
        if (task.status != PlanStatus.IN_PROGRESS) return null
        return when (event) {
            PlanEvent.START -> null
            PlanEvent.ASK -> copy(awaitingInput = true)
            PlanEvent.VERIFIED -> finish(PlanStatus.COMPLETED)
            PlanEvent.INTERRUPT -> finish(PlanStatus.PAUSED)
            PlanEvent.STOP -> finish(PlanStatus.CANCELLED)
        }
    }

    private fun finish(status: PlanStatus) = PlanExecution(TaskState(task.id, status), run)
}
