package vox.domain

@JvmInline
value class TaskId(val value: String)

enum class PlanStatus(val unfinished: Boolean) {
    PLANNED(true),
    IN_PROGRESS(true),
    PAUSED(true),
    COMPLETED(false),
    CANCELLED(false),
}

data class TaskState(val id: TaskId, val status: PlanStatus)
