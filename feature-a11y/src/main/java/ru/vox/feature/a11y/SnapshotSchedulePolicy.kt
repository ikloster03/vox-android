package ru.vox.feature.a11y

/**
 * Gates event-driven accessibility distillation so idle window-content churn
 * (e.g. Telegram) does not spam snapshots every few seconds.
 * On-demand reads ([VoxAccessibilityService.currentDistilledNodes] etc.) stay
 * independent of this policy.
 */
object SnapshotSchedulePolicy {
    /** True only while a task / explorer / scenario run is active. */
    fun shouldScheduleEventDistill(executionActive: Boolean): Boolean = executionActive
}
