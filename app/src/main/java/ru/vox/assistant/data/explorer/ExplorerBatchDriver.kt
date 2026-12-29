package ru.vox.assistant.data.explorer

import ru.vox.core.agent.BuiltinTools
import ru.vox.core.agent.StallDetector
import ru.vox.feature.a11y.explorer.AppExplorerEngine
import ru.vox.feature.a11y.explorer.ExplorerScreenSnapshot
import ru.vox.feature.a11y.explorer.ExplorerTreeDriver

/**
 * Wraps the single-app explorer driver for batch runs.
 * Refuses every action once [stopReason] is set and feeds clicks to [StallDetector].
 */
internal class ExplorerBatchDriver(
    private val delegate: ExplorerTreeDriver,
    private val stopReason: () -> String?,
    private val stallDetector: StallDetector = StallDetector(
        noChangeUiActionLimit = STALL_NO_CHANGE_LIMIT,
    ),
) : ExplorerTreeDriver {

    @Volatile
    var engine: AppExplorerEngine? = null

    @Volatile
    var stall: StallDetector.Stall? = null
        private set

    private var pendingClick: Pair<String, Boolean>? = null
    private var lastSnapshot: ExplorerScreenSnapshot? = null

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
        pendingClick?.let { (action, ok) ->
            pendingClick = null
            val detected = stallDetector.observe(
                StallDetector.Observation(
                    toolName = BuiltinTools.UI_ACTION,
                    argumentsNormalized = action,
                    screenFingerprint = AppExplorerEngine.screenSignature(snapshot),
                    isError = !ok,
                ),
            )
            if (detected != null) {
                stall = detected
                engine?.cancel(STALL_REASON)
            }
        }
        return snapshot
    }

    override fun click(nodeId: Int): Boolean {
        if (blocked()) return false
        val before = lastSnapshot?.let { AppExplorerEngine.screenSignature(it).hashCode() } ?: 0
        val ok = delegate.click(nodeId)
        // Node ids are reused across screens, so the source screen is part of the action.
        pendingClick = "screen=$before;node=$nodeId" to ok
        return ok
    }

    override fun pressBack(): Boolean = !blocked() && delegate.pressBack()

    override fun settle() {
        if (!blocked()) delegate.settle()
    }

    override fun openApp(packageName: String): Boolean =
        !blocked() && delegate.openApp(packageName)

    override fun uiEventCount(): Long? = if (blocked()) null else delegate.uiEventCount()

    override fun onWaiting() {
        if (!blocked()) delegate.onWaiting()
    }

    companion object {
        const val STALL_REASON = "stall"

        /** Explorer probes many sibling controls, so allow more no-op taps than the ReAct loop. */
        const val STALL_NO_CHANGE_LIMIT = 12
    }
}
