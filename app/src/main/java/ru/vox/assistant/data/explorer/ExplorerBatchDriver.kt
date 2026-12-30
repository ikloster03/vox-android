package ru.vox.assistant.data.explorer

import ru.vox.core.agent.StallDetector
import ru.vox.feature.a11y.explorer.AppExplorerEngine
import ru.vox.feature.a11y.explorer.ExplorerScreenSnapshot
import ru.vox.feature.a11y.explorer.ExplorerStatusClassifier
import ru.vox.feature.a11y.explorer.ExplorerTapOutcome
import ru.vox.feature.a11y.explorer.ExplorerTreeDriver

/**
 * Wraps the single-app explorer driver for batch runs.
 * Refuses every action once [stopReason] is set and detects stalls from settled taps.
 * Only a new structural screen or a new recipe counts as progress.
 */
internal class ExplorerBatchDriver(
    private val delegate: ExplorerTreeDriver,
    private val stopReason: () -> String?,
    private val noProgressLimit: Int = STALL_NO_CHANGE_LIMIT,
) : ExplorerTreeDriver {

    @Volatile
    var engine: AppExplorerEngine? = null

    @Volatile
    var stall: StallDetector.Stall? = null
        private set

    private var lastSnapshot: ExplorerScreenSnapshot? = null
    private var noProgressStreak = 0

    private fun blocked(): Boolean {
        val reason = stopReason() ?: stall?.let { STALL_REASON } ?: return false
        // Re-apply on every call: explore() clears a cancel issued before it started.
        engine?.cancel(reason)
        return true
    }

    override fun currentSnapshot(): ExplorerScreenSnapshot {
        if (blocked()) {
            return lastSnapshot ?: ExplorerScreenSnapshot(packageName = null, nodes = emptyList())
        }
        val snapshot = delegate.currentSnapshot()
        lastSnapshot = snapshot
        return snapshot
    }

    override fun onTapSettled(outcome: ExplorerTapOutcome) {
        if (blocked()) return
        if (outcome.progressed) {
            noProgressStreak = 0
            return
        }
        noProgressStreak += 1
        if (noProgressStreak >= noProgressLimit) {
            stall = StallDetector.Stall(
                reason = StallDetector.StallReason.UI_NO_SCREEN_CHANGE,
                stuckOn = "explorer_tap",
                likelyCause = "no new structural screen or recipe",
                consecutiveCount = noProgressStreak,
            )
            engine?.cancel(STALL_REASON)
        }
    }

    override fun click(nodeId: Int): Boolean = !blocked() && delegate.click(nodeId)

    override fun pressBack(): Boolean = !blocked() && delegate.pressBack()

    override fun settle() {
        if (!blocked()) delegate.settle()
    }

    override fun openApp(packageName: String): Boolean =
        !blocked() && delegate.openApp(packageName)

    companion object {
        const val STALL_REASON = ExplorerStatusClassifier.REASON_STALL

        /** Explorer probes many sibling controls, so allow more no-op taps than the ReAct loop. */
        const val STALL_NO_CHANGE_LIMIT = 12
    }
}
