package ru.vox.assistant.ui.assistant

import ru.vox.assistant.data.explorer.AppExplorerBatchSession
import ru.vox.assistant.data.explorer.AppExplorerSession
import ru.vox.core.debug.VoxDebugLog
import ru.vox.feature.a11y.ActionAutomationHooks

/**
 * Single fan-out for the overlay Stop button (`VoxActionStop`).
 * Every session that can own the action overlay is stopped from here.
 */
object OverlayStopDispatcher {
    const val REASON = "overlay_stop"
    private const val TAG = "OverlayStop"

    fun install(
        stopAgent: () -> Unit,
        explorer: AppExplorerSession,
        batch: AppExplorerBatchSession,
        stopSelfCheck: () -> Unit,
    ) {
        ActionAutomationHooks.onStopRequested = {
            // Stop the queue first so no next app can be launched while the agent winds down.
            attempt("batch") { batch.stop(reason = REASON) }
            attempt("agent") { stopAgent() }
            attempt("explorer") { explorer.stop(reason = REASON) }
            attempt("self_check") { stopSelfCheck() }
        }
    }

    /**
     * Extends the existing auto-pause hooks so user takeover and Accessibility loss
     * also end a running batch. Call after [ActionTransparencyCoordinator.installHooks].
     */
    fun installBatchLifecycle(batch: AppExplorerBatchSession) {
        val agentRunning = ActionAutomationHooks.isExecutionRunning
        val agentIntervention = ActionAutomationHooks.onUserIntervention
        ActionAutomationHooks.isExecutionRunning = { agentRunning() || batch.isRunning() }
        ActionAutomationHooks.onUserIntervention = {
            agentIntervention()
            attempt("batch_intervention") { batch.stop(reason = "user_intervention") }
        }
        ActionAutomationHooks.onAccessibilityDisconnected = {
            attempt("batch_disconnect") { batch.interrupt(reason = "a11y_disconnected") }
        }
    }

    private inline fun attempt(what: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            VoxDebugLog.e(TAG, "$what failed: ${t.stackTraceToString()}")
        }
    }
}
