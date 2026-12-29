package ru.vox.feature.a11y

/**
 * Bridge between the accessibility service (auto-pause / overlay) and the app-layer
 * [ru.vox.core.agent.ActionExecutionTracker]. Wired from [ru.vox.assistant.VoxApp].
 */
object ActionAutomationHooks {
    data class HighlightReport(
        val label: String,
        val packageName: String? = null,
        val left: Int? = null,
        val top: Int? = null,
        val right: Int? = null,
        val bottom: Int? = null,
    )

    @Volatile
    var isExecutionRunning: () -> Boolean = { false }

    /** Runs that need event snapshots without changing auto-pause behavior. */
    @Volatile
    var isSnapshotConsumerActive: () -> Boolean = { false }

    @Volatile
    var onUserIntervention: () -> Unit = {}

    /**
     * Explicit Stop from the overlay button — full cancel, not auto-pause.
     * Wired from app layer to cancel agent / explorer / self-check.
     */
    @Volatile
    var onStopRequested: () -> Unit = {}

    /**
     * Accessibility service unbound / destroyed — end explorer batch as INTERRUPTED.
     * Must NOT auto-resume work after reconnect.
     */
    @Volatile
    var onAccessibilityDisconnected: () -> Unit = {}

    /** Optional target highlight while a run is active (semantic click / gesture). */
    @Volatile
    var onHighlightBounds: (HighlightReport) -> Unit = {}
}
