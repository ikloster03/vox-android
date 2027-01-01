package ru.vox.assistant.data

import ru.vox.core.debug.VoxDebugLog

/**
 * After a process death, leftover [PlanTaskStatus.IN_PROGRESS] rows would stay
 * forever «Активна» with no live tracker. Rewrite them to [PlanTaskStatus.PAUSED].
 * Does not persist by itself — caller commits when the list actually changes.
 */
internal object PlanOrphanRecovery {
    private const val TAG = "PlanOrphanRecovery"

    fun recoverOrphanedInProgress(
        tasks: List<PlanTask>,
        nowMs: Long = System.currentTimeMillis(),
        note: String = PlanRepository.ORPHAN_RESTART_NOTE,
    ): List<PlanTask> {
        var changed = false
        val out = tasks.map { task ->
            if (task.status != PlanTaskStatus.IN_PROGRESS) {
                task
            } else {
                changed = true
                val step = when {
                    task.lastCompletedStep.isNullOrBlank() -> note
                    task.lastCompletedStep.contains(note) -> task.lastCompletedStep
                    else -> "${task.lastCompletedStep} · $note"
                }
                task.copy(
                    status = PlanTaskStatus.PAUSED,
                    lastCompletedStep = step,
                    updatedAt = nowMs,
                )
            }
        }
        if (changed) {
            val recovered = out.count {
                it.status == PlanTaskStatus.PAUSED &&
                    it.lastCompletedStep?.contains(note) == true
            }
            VoxDebugLog.i(TAG, "recovered $recovered orphaned IN_PROGRESS → PAUSED")
        }
        return if (changed) out else tasks
    }
}
