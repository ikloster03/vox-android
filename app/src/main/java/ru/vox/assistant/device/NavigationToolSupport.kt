package ru.vox.assistant.device

import ru.vox.core.agent.ActionExecutionTracker
import ru.vox.core.agent.ToolResult
import ru.vox.core.debug.VoxDebugLog
import ru.vox.feature.a11y.DeliveryOutcome
import ru.vox.feature.a11y.PostActionScreenPayload
import ru.vox.feature.a11y.ScreenChangeFlags
import ru.vox.feature.a11y.ScreenDistiller
import ru.vox.feature.a11y.ScreenSettleMode
import ru.vox.feature.a11y.ScreenSettleWaiter
import ru.vox.feature.a11y.ScreenSignature
import ru.vox.feature.a11y.ScrollTargetPolicy
import ru.vox.feature.a11y.ScrollUntilSnapshot
import ru.vox.feature.a11y.UiNodeSelector
import ru.vox.feature.a11y.VoxAccessibilityService
import ru.vox.feature.a11y.WaitForSnapshot

/**
 * Shared post-action settle + snapshot helpers for navigation tools.
 */
object NavigationToolSupport {

    data class PreActionSnapshot(
        val packageName: String?,
        val screenJson: String,
        val nodes: List<ScreenDistiller.DistilledNode>,
        val signature: ScreenSignature,
    )

    fun shouldAbort(tracker: ActionExecutionTracker?): Boolean =
        tracker?.isPaused() == true

    fun capture(service: VoxAccessibilityService?): PreActionSnapshot {
        if (service == null) {
            return PreActionSnapshot(
                packageName = null,
                screenJson = "[]",
                nodes = emptyList(),
                signature = ScreenSignature.from(null, "[]"),
            )
        }
        val nodes = service.currentDistilledNodes()
        val screenJson = service.lastDistilledJson.ifBlank { ScreenDistiller().encode(nodes) }
        val pkg = service.lastSnapshotPackage()
            ?: nodes.firstOrNull()?.packageName
        return PreActionSnapshot(
            packageName = pkg,
            screenJson = screenJson,
            nodes = nodes,
            signature = ScreenSignature.from(pkg, screenJson, nodes),
        )
    }

    suspend fun settleAndCapture(
        service: VoxAccessibilityService?,
        mode: ScreenSettleMode,
        tracker: ActionExecutionTracker?,
    ): PreActionSnapshot {
        if (mode == ScreenSettleMode.NONE || shouldAbort(tracker)) {
            return capture(service)
        }
        ScreenSettleWaiter.waitUntilSettled(
            mode = mode,
            shouldAbort = { shouldAbort(tracker) },
            readSignature = {
                val snap = capture(service)
                snap.signature
            },
        )
        return capture(service)
    }

    fun wrapResult(
        humanMessage: String,
        outcome: DeliveryOutcome,
        before: PreActionSnapshot,
        after: PreActionSnapshot,
        includeScreen: Boolean,
        ok: Boolean,
    ): ToolResult {
        val flags = ScreenChangeFlags.compare(before.signature, after.signature)
        val payload = PostActionScreenPayload.format(
            message = humanMessage,
            outcome = outcome,
            windowChanged = flags.windowChanged,
            appChanged = flags.appChanged,
            screenJson = after.screenJson.takeIf { includeScreen },
        )
        return if (ok) ToolResult.Ok(payload) else ToolResult.Err(payload)
    }

    fun waitForSnapshot(service: VoxAccessibilityService?): WaitForSnapshot {
        val snap = capture(service)
        return WaitForSnapshot(
            packageName = snap.packageName,
            nodes = snap.nodes,
            screenJson = snap.screenJson,
        )
    }

    /** Vertical scroll on the best list target, reverting if the tab changed. */
    suspend fun scrollVertically(
        service: VoxAccessibilityService,
        backward: Boolean,
        preferredId: Int? = null,
        tracker: ActionExecutionTracker? = null,
    ): ScrollTargetPolicy.GuardedScrollResult =
        ScrollTargetPolicy.scrollWithTabGuard(
            direction = if (backward) ScrollTargetPolicy.Direction.UP else ScrollTargetPolicy.Direction.DOWN,
            preferredId = preferredId,
            memory = service.scrollExclusions,
            readNodes = { service.currentDistilledNodes() },
            scrollNode = { id, down ->
                val result = service.performVerticalScroll(id, down)
                result.ok to result.method
            },
            clickNode = { id -> service.performSemanticClick(id) },
            settle = { settleAndCapture(service, ScreenSettleMode.FAST, tracker) },
            shouldAbort = { shouldAbort(tracker) },
            log = { line -> VoxDebugLog.i("A11y", line) },
        )

    fun scrollUntilSnapshot(service: VoxAccessibilityService?): ScrollUntilSnapshot {
        val snap = capture(service)
        return ScrollUntilSnapshot(
            packageName = snap.packageName,
            nodes = snap.nodes,
            screenJson = snap.screenJson,
            signature = snap.signature,
        )
    }

    fun resolveClickTarget(
        nodes: List<ScreenDistiller.DistilledNode>,
        nodeId: Int?,
        selector: UiNodeSelector?,
    ): ScreenDistiller.DistilledNode? {
        if (nodeId != null) {
            return nodes.firstOrNull { it.id == nodeId }
        }
        if (selector != null) {
            return ru.vox.feature.a11y.UiNodeSelectorMatcher.find(nodes, selector)
        }
        return null
    }

    fun includeScreen(mode: ScreenSettleMode, tracker: ActionExecutionTracker?): Boolean =
        mode != ScreenSettleMode.NONE && !shouldAbort(tracker)
}
