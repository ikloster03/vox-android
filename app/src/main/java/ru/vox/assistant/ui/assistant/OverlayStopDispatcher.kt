package ru.vox.assistant.ui.assistant

import ru.vox.assistant.data.explorer.AppExplorerBatchSession
import ru.vox.assistant.data.explorer.AppExplorerSession
import ru.vox.assistant.data.scenarios.ScenarioBatchSession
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
        scenarios: ScenarioBatchSession? = null,
    ) {
        ActionAutomationHooks.onStopRequested = {
            // Stop queues first so no next item launches while the agent winds down.
            attempt("scenarios") { scenarios?.stop(reason = REASON) }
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
    fun installBatchLifecycle(
        batch: AppExplorerBatchSession,
        scenarios: ScenarioBatchSession? = null,
        explorer: AppExplorerSession? = null,
    ) {
        val agentRunning = ActionAutomationHooks.isExecutionRunning
        val agentIntervention = ActionAutomationHooks.onUserIntervention
        ActionAutomationHooks.isExecutionRunning = {
            agentRunning() || batch.isRunning() || scenarios?.isRunning() == true
        }
        ActionAutomationHooks.isSnapshotConsumerActive = { explorer?.isRunning() == true }
        ActionAutomationHooks.onUserIntervention = {
            agentIntervention()
            attempt("batch_intervention") { batch.stop(reason = "user_intervention") }
            attempt("scenarios_intervention") { scenarios?.stop(reason = "user_intervention") }
        }
        ActionAutomationHooks.onAccessibilityDisconnected = {
            attempt("batch_disconnect") { batch.interrupt(reason = "a11y_disconnected") }
            attempt("scenarios_disconnect") {
                scenarios?.interrupt(reason = "a11y_disconnected")
            }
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
