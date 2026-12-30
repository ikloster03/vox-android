package ru.vox.feature.a11y

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import ru.vox.core.debug.VoxDebugLog
import ru.vox.feature.a11y.explorer.ExplorerNode
import ru.vox.feature.a11y.explorer.ExplorerScreenSnapshot
import ru.vox.feature.a11y.vision.SecureScreenshotCapturer
import ru.vox.feature.a11y.vision.VisionSecurityGuard

/**
 * TalkBack-safe accessibility service.
 * Prefers semantic CLICK / SET_TEXT / SCROLL; falls back to a short
 * [dispatchGesture] tap when ACTION_CLICK fails (common in Telegram lists).
 *
 * Snapshots ignore the Vox overlay package so [lastDistilledJson] keeps the
 * app behind the assistant sheet.
 */
class VoxAccessibilityService : AccessibilityService() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val distiller = ScreenDistiller()
    private val snapshotLogDeduper = A11ySnapshotLogDeduper()
    /** Larger budget for deterministic scenarios so lower controls are not cut off. */
    private val scenarioDistiller = ScreenDistiller(maxNodes = SCENARIO_MAX_NODES)
    private val windowPackages = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    @Volatile private var trackingWindows = false
    private val screenshotCapturer = SecureScreenshotCapturer()
    private var debounceRunnable: Runnable? = null
    private var highlightOverlay: ActionHighlightOverlay? = null
    private var stopOverlay: ActionStopOverlay? = null

    @Volatile
    var lastDistilledJson: String = "[]"
        private set

    @Volatile
    private var lastDistilledPackage: String? = null

    @Volatile
    private var snapshotStale = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        VoxDebugLog.i(TAG, "onServiceConnected")
        ensureOverlay()
        TalkBackBridge.announce(this, "Сервис доступности Vox подключён")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val eventPackage = event.packageName?.toString()
        if (isOwnPackage(eventPackage)) {
            // Ignore overlay / own-UI events so typing in Vox Chat stays smooth
            // and we don't overwrite the underlying app snapshot.
            return
        }
        maybeAutoPauseOnUserIntervention(event.eventType, eventPackage)
        if (trackingWindows && event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            !eventPackage.isNullOrBlank()
        ) {
            windowPackages += eventPackage
        }
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
            -> {
                // Idle content churn (Telegram, clocks, …) must not distill.
                // On-demand currentDistilledNodes / currentScreenJson still work.
                if (SnapshotSchedulePolicy.shouldScheduleEventDistill(snapshotsActive())) {
                    scheduleDistill()
                } else {
                    snapshotStale = true
                }
            }
        }
    }

    override fun onInterrupt() {
        debounceRunnable?.let { mainHandler.removeCallbacks(it) }
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        tearDownOverlay()
        // Clear live bind state immediately — Settings may still show Accessibility on.
        if (instance === this) instance = null
        VoxDebugLog.i(TAG, "onUnbind — service instance cleared")
        runCatching { ActionAutomationHooks.onAccessibilityDisconnected() }
            .onFailure { VoxDebugLog.e(TAG, "disconnect hook failed: ${it.stackTraceToString()}") }
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        tearDownOverlay()
        if (instance === this) instance = null
        runCatching { ActionAutomationHooks.onAccessibilityDisconnected() }
            .onFailure { VoxDebugLog.e(TAG, "disconnect hook failed: ${it.stackTraceToString()}") }
        super.onDestroy()
    }

    /** Update highlight overlay from the action tracker (main-thread safe). */
    fun updateHighlight(state: OverlayHighlightState) {
        ensureOverlay()
        highlightOverlay?.render(state)
        syncStopOverlay(state.visible && !state.paused)
    }

    fun hideHighlightSoon() {
        highlightOverlay?.hideSoon()
        stopOverlay?.hide()
    }

    /** Immediate detach — used on PAUSED / cancel / delete / idle. */
    fun hideHighlightImmediate() {
        highlightOverlay?.hideImmediate()
        stopOverlay?.hideImmediate()
    }

    /** Manual smoke probe from the Test screen — no LLM turn required. */
    fun probeHighlightOverlay(
        label: String = ActionHighlightOverlay.PROBE_LABEL,
        durationMs: Long = ActionHighlightOverlay.PROBE_DURATION_MS,
    ): Boolean {
        ensureOverlay()
        val overlay = highlightOverlay
        if (overlay == null) {
            VoxDebugLog.e(TAG, "probe failed — overlay unavailable")
            return false
        }
        VoxDebugLog.i(TAG, "probe highlight requested")
        overlay.showProbe(label = label, durationMs = durationMs)
        syncStopOverlay(true)
        // Probe auto-hides highlight soon — hide stop with the same delay path.
        mainHandler.postDelayed({ syncStopOverlay(false) }, durationMs)
        return true
    }

    private fun ensureOverlay() {
        if (highlightOverlay == null) {
            // Must pass the AccessibilityService itself — never applicationContext.
            highlightOverlay = ActionHighlightOverlay(this)
            VoxDebugLog.i(TAG, "highlight overlay host created")
        }
        if (stopOverlay == null) {
            stopOverlay = ActionStopOverlay(this)
            VoxDebugLog.i(TAG, "stop overlay host created")
        }
    }

    private fun syncStopOverlay(show: Boolean) {
        ensureOverlay()
        if (show) {
            stopOverlay?.show()
        } else {
            stopOverlay?.hideImmediate()
        }
    }

    private fun tearDownOverlay() {
        stopOverlay?.detach()
        stopOverlay = null
        highlightOverlay?.detach()
        highlightOverlay = null
        VoxDebugLog.i(TAG, "highlight + stop overlays torn down")
    }

    private fun reportHighlightBounds(
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        packageName: String?,
        label: String,
    ) {
        if (!ActionAutomationHooks.isExecutionRunning()) return
        if (!SemanticClickHelper.isValidTapBounds(left, top, right, bottom)) return
        ActionAutomationHooks.onHighlightBounds(
            ActionAutomationHooks.HighlightReport(
                label = label,
                packageName = packageName,
                left = left,
                top = top,
                right = right,
                bottom = bottom,
            ),
        )
    }

    private fun maybeAutoPauseOnUserIntervention(eventType: Int, eventPackage: String?) {
        val shouldPause = UserInterventionPolicy.shouldAutoPause(
            executionActive = ActionAutomationHooks.isExecutionRunning(),
            ownActionActive = VoxActionMarker.isOwnActionActive(),
            eventType = eventType,
            eventPackage = eventPackage,
            ownPackage = this.packageName ?: OWN_PACKAGE,
        )
        if (shouldPause) {
            VoxDebugLog.i(
                TAG,
                "user intervention → auto-pause type=$eventType pkg=${eventPackage ?: "?"}",
            )
            ActionAutomationHooks.onUserIntervention()
        }
    }

    private fun snapshotsActive(): Boolean =
        ActionAutomationHooks.isExecutionRunning() || ActionAutomationHooks.isSnapshotConsumerActive()

    /** One on-demand snapshot, e.g. right before the assistant covers the screen. */
    fun captureSnapshotNow() {
        val selected = preferredRootSelection() ?: return
        try {
            lastDistilledJson = distiller.distill(selected.root)
            lastDistilledPackage = selected.packageName
            snapshotStale = false
        } finally {
            selected.root.recycle()
        }
    }

    private fun scheduleDistill() {
        debounceRunnable?.let { mainHandler.removeCallbacks(it) }
        val runnable = Runnable {
            if (!SnapshotSchedulePolicy.shouldScheduleEventDistill(snapshotsActive())) {
                snapshotStale = true
                return@Runnable
            }
            snapshotStale = false
            val selected = preferredRootSelection()
            if (selected == null) {
                VoxDebugLog.d(
                    TAG,
                    "snapshot skipped (own overlay or no root); windows=${windows?.size ?: 0}; keeping previous",
                )
                return@Runnable
            }
            val root = selected.root
            try {
                lastDistilledJson = distiller.distill(root)
                lastDistilledPackage = selected.packageName
                val nodeCount = Regex(""""id"\s*:""").findAll(lastDistilledJson).count()
                val decision = snapshotLogDeduper.evaluate(
                    A11ySnapshotLogDeduper.Signature(
                        packageName = selected.packageName ?: "?",
                        windowCount = selected.windowCount,
                        nodeCount = nodeCount,
                        bytes = lastDistilledJson.length,
                    ),
                )
                if (decision.shouldLog) {
                    VoxDebugLog.d(TAG, decision.message)
                }
            } finally {
                root.recycle()
            }
        }
        debounceRunnable = runnable
        mainHandler.postDelayed(runnable, DEBOUNCE_MS)
    }

    /**
     * Semantic click by distilled [nodeId]. When rematch misses but [fallback*] bounds
     * are valid, falls back to a coordinate [dispatchGesture] tap (Telegram Send).
     */
    fun performSemanticClick(
        nodeId: Int,
        fallbackLeft: Int? = null,
        fallbackTop: Int? = null,
        fallbackRight: Int? = null,
        fallbackBottom: Int? = null,
        highlightLabel: String? = null,
        toggleOnly: Boolean = false,
    ): Boolean {
        VoxActionMarker.markVoxAction()
        val node = findNodeByDistilledId(nodeId)
        if (node != null) {
            return try {
                clickWithFallbacks(node, highlightLabel = highlightLabel, allowParentWalk = !toggleOnly)
            } finally {
                node.recycle()
            }
        }
        if (
            fallbackLeft != null && fallbackTop != null &&
            fallbackRight != null && fallbackBottom != null &&
            SemanticClickHelper.isValidTapBounds(
                fallbackLeft,
                fallbackTop,
                fallbackRight,
                fallbackBottom,
            )
        ) {
            VoxDebugLog.w(TAG, "click rematch miss id=$nodeId — gesture by distilled bounds")
            return performGestureTapAt(
                fallbackLeft,
                fallbackTop,
                fallbackRight,
                fallbackBottom,
                highlightLabel = highlightLabel,
            )
        }
        VoxDebugLog.w(TAG, "click rematch miss id=$nodeId — no valid fallback bounds")
        return false
    }

    /** Live `isVisibleToUser` for a distilled id; true when the node cannot be probed. */
    fun isDistilledNodeVisible(nodeId: Int): Boolean {
        val node = findNodeByDistilledId(nodeId) ?: return true
        return try {
            node.isVisibleToUser
        } finally {
            node.recycle()
        }
    }

    /** Bounds of windows layered above the app window (excluding Vox's own overlay). */
    fun occludingWindowBounds(): List<ClickOcclusionPolicy.Bounds> {
        val windowList = windows ?: return emptyList()
        val selected = preferredRootSelection() ?: return emptyList()
        val appWindowId = selected.root.windowId
        selected.root.recycle()
        val appWindow = windowList.firstOrNull { it.id == appWindowId } ?: return emptyList()
        val appLayer = appWindow.layer
        val appBounds = Rect().also { appWindow.getBoundsInScreen(it) }
        val appArea = appBounds.width().toLong() * appBounds.height()
        val out = mutableListOf<ClickOcclusionPolicy.Bounds>()
        for (window in windowList) {
            if (window.layer <= appLayer) continue
            if (window.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) continue
            val root = window.root ?: continue
            val pkg = root.packageName?.toString()
            root.recycle()
            if (isOwnPackage(pkg)) continue
            val r = Rect()
            window.getBoundsInScreen(r)
            val area = r.width().toLong() * r.height()
            // Full-screen transparent system layers are not real occluders.
            val fullScreenSystem = window.type != android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION &&
                appArea > 0 && area * 10 >= appArea * 8
            if (r.width() > 0 && r.height() > 0 && !fullScreenSystem) {
                out += ClickOcclusionPolicy.Bounds(r.left, r.top, r.right, r.bottom)
            }
        }
        return out
    }

    /**
     * Walks visible accessibility windows (skipping the Vox overlay) and collects
     * password / autofill / package probes for [VisionSecurityGuard].
     */
    fun visionNodeProbes(): List<VisionSecurityGuard.NodeProbe> {
        val out = mutableListOf<VisionSecurityGuard.NodeProbe>()
        val windowList = windows
        if (!windowList.isNullOrEmpty()) {
            for (window in windowList) {
                val root = window.root ?: continue
                try {
                    if (isOwnPackage(root.packageName?.toString())) continue
                    collectVisionProbes(root, out)
                } finally {
                    root.recycle()
                }
            }
            return out
        }
        val selected = preferredRootSelection() ?: return emptyList()
        return try {
            collectVisionProbes(selected.root, out)
            out
        } finally {
            selected.root.recycle()
        }
    }

    /**
     * Packages of interactive windows used by the vision guard.
     * Unfocused SystemUI chrome (status / nav bar) is omitted while a real app
     * window is present so vision is not blocked on every screen.
     */
    fun visionWindowPackages(): List<String> {
        val result = linkedSetOf<String>()
        val windowList = windows
        if (!windowList.isNullOrEmpty()) {
            data class Seen(val window: AccessibilityWindowInfo, val packageName: String)
            val seen = mutableListOf<Seen>()
            var hasNonSystemApp = false
            for (window in windowList) {
                val root = window.root
                val pkg = root?.packageName?.toString()
                root?.recycle()
                if (pkg.isNullOrBlank() || isOwnPackage(pkg)) continue
                seen += Seen(window, pkg)
                val systemish = VisionSecurityGuard.isSystemWindowPackage(pkg) ||
                    window.type == AccessibilityWindowInfo.TYPE_SYSTEM
                if (!systemish) hasNonSystemApp = true
            }
            for (item in seen) {
                val systemish = VisionSecurityGuard.isSystemWindowPackage(item.packageName)
                val focused = item.window.isFocused || item.window.isActive
                if (systemish && hasNonSystemApp && !focused) continue
                result += item.packageName
            }
        }
        val selected = preferredRootSelection()
        if (selected != null) {
            try {
                selected.packageName?.let { pkg ->
                    if (!isOwnPackage(pkg)) result += pkg
                }
            } finally {
                selected.root.recycle()
            }
        }
        return result.toList()
    }

    suspend fun captureSecureScreenshotForVision(
        enabled: Boolean,
        callsThisTurn: Int,
        localeIsRu: Boolean,
    ): SecureScreenshotCapturer.CaptureResult {
        ensureOverlay()
        val overlay = highlightOverlay
        val stop = stopOverlay
        val wasShowing = overlay?.isSessionVisible() == true
        // Blank glow/pill/stop so vision JPEG never includes overlay chrome.
        overlay?.suppressForScreenshot(true)
        stop?.suppressForScreenshot(true)
        return try {
            screenshotCapturer.capture(
                service = this,
                enabled = enabled,
                callsThisTurn = callsThisTurn,
                nodes = visionNodeProbes(),
                windowPackages = visionWindowPackages(),
                localeIsRu = localeIsRu,
            )
        } finally {
            // Restore only when the session still wants chrome (still RUNNING).
            // If pause/cancel hid the overlay during capture, sessionVisible is false
            // and suppress-clear keeps the View invisible / already detached.
            val restore = ActionOverlaySuppressPolicy.shouldRestoreAfterCapture(
                wasShowingBeforeSuppress = wasShowing,
                runStillActive = overlay?.isSessionVisible() == true,
            )
            overlay?.suppressForScreenshot(false)
            stop?.suppressForScreenshot(false)
            if (!restore && overlay?.isSessionVisible() != true) {
                stop?.hideImmediate()
                VoxDebugLog.i(TAG, "vision capture — overlay left hidden (not running)")
            }
        }
    }

    /** Small bounds around a screen point so [performGestureTapAt] can tap vision coordinates. */
    fun performGestureTapAtPoint(x: Int, y: Int): Boolean {
        val pad = VISION_TAP_PAD_PX
        return performGestureTapAt(x - pad, y - pad, x + pad, y + pad)
    }

    private fun collectVisionProbes(
        node: AccessibilityNodeInfo,
        out: MutableList<VisionSecurityGuard.NodeProbe>,
        depth: Int = 0,
    ) {
        if (out.size >= VISION_PROBE_LIMIT || depth > VISION_PROBE_MAX_DEPTH) return
        out += VisionSecurityGuard.NodeProbe(
            isPassword = node.isPassword,
            inputType = node.inputType,
            autofillHints = autofillHintsOf(node),
            packageName = node.packageName?.toString(),
        )
        for (i in 0 until node.childCount) {
            if (out.size >= VISION_PROBE_LIMIT) return
            val child = node.getChild(i) ?: continue
            try {
                collectVisionProbes(child, out, depth + 1)
            } finally {
                child.recycle()
            }
        }
    }

    /**
     * Public SDK [AccessibilityNodeInfo] has no getAutofillHints(); probe via
     * reflection when a hidden/runtime method exists, otherwise empty.
     */
    private fun autofillHintsOf(node: AccessibilityNodeInfo): List<String> {
        return runCatching {
            val method = node.javaClass.methods.firstOrNull { candidate ->
                candidate.name == "getAutofillHints" && candidate.parameterCount == 0
            } ?: return emptyList()
            val raw = method.invoke(node) as? Array<*> ?: return emptyList()
            raw.mapNotNull { it?.toString()?.takeIf(String::isNotBlank) }
        }.getOrDefault(emptyList())
    }

    /** Direct center-tap by screen bounds (Send retry / rematch miss). */
    fun performGestureTapAt(
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        highlightLabel: String? = null,
    ): Boolean {
        VoxActionMarker.markVoxAction()
        if (!SemanticClickHelper.isValidTapBounds(left, top, right, bottom)) {
            VoxDebugLog.w(TAG, "gesture tap skipped — invalid bounds [$left,$top,$right,$bottom]")
            return false
        }
        reportHighlightBounds(
            left = left,
            top = top,
            right = right,
            bottom = bottom,
            packageName = lastDistilledPackage,
            label = highlightLabel?.takeIf { it.isNotBlank() } ?: ActionStepLabel.click(null),
        )
        val x = SemanticClickHelper.tapCenterX(left, right)
        val y = SemanticClickHelper.tapCenterY(top, bottom)
        val gestured = dispatchTapGesture(x, y)
        VoxDebugLog.i(TAG, "click ACTION_CLICK=false → gesture tap ($x,$y) → $gestured")
        return gestured
    }

    /**
     * 1) ACTION_CLICK on the node
     * 2) walk clickable parents (skip RecyclerView / ListView)
     * 3) short gesture tap at the center of [boundsInScreen] when ACTION_CLICK failed
     *    (skipped when [allowGestureFallback] is false — App Explorer containment)
     */
    private fun clickWithFallbacks(
        start: AccessibilityNodeInfo,
        allowGestureFallback: Boolean = true,
        highlightLabel: String? = null,
        allowParentWalk: Boolean = true,
    ): Boolean {
        val startBounds = Rect()
        start.getBoundsInScreen(startBounds)
        val spoken = start.text?.toString()?.takeIf { it.isNotBlank() }
            ?: start.contentDescription?.toString()?.takeIf { it.isNotBlank() }
        if (
            VoxOverlayTapGuard.isExcludedTapTarget(
                packageName = start.packageName?.toString(),
                windowTitle = null,
                contentDescription = spoken,
                ownPackage = this.packageName ?: OWN_PACKAGE,
            )
        ) {
            VoxDebugLog.w(TAG, "click refused — Vox overlay / stop control is not a tap target")
            return false
        }
        val clickLabel = highlightLabel?.takeIf { it.isNotBlank() }
            ?: ActionStepLabel.click(spoken)
        reportHighlightBounds(
            left = startBounds.left,
            top = startBounds.top,
            right = startBounds.right,
            bottom = startBounds.bottom,
            packageName = start.packageName?.toString(),
            label = clickLabel,
        )
        if (tryActionClick(start)) {
            VoxDebugLog.d(TAG, "click ACTION_CLICK ok")
            return true
        }
        VoxDebugLog.d(
            TAG,
            "click ACTION_CLICK=false — trying parents" +
                if (allowGestureFallback) " / gesture" else " (no gesture)",
        )

        var parent = if (allowParentWalk) start.parent else null
        var depth = 0
        try {
            while (parent != null && depth < SemanticClickHelper.MAX_PARENT_WALK) {
                val parentCls = parent.className?.toString()
                if (!SemanticClickHelper.shouldContinueParentWalk(depth, parentCls)) {
                    VoxDebugLog.d(TAG, "click parent walk stop at depth=$depth cls=$parentCls")
                    break
                }
                if (parent.isClickable && tryActionClick(parent)) {
                    val parentBounds = Rect()
                    parent.getBoundsInScreen(parentBounds)
                    reportHighlightBounds(
                        left = parentBounds.left,
                        top = parentBounds.top,
                        right = parentBounds.right,
                        bottom = parentBounds.bottom,
                        packageName = parent.packageName?.toString(),
                        label = clickLabel,
                    )
                    VoxDebugLog.d(TAG, "click parent ACTION_CLICK ok depth=$depth cls=$parentCls")
                    return true
                }
                val next = parent.parent
                parent.recycle()
                parent = next
                depth++
            }
        } finally {
            parent?.recycle()
        }

        if (!allowGestureFallback) {
            VoxDebugLog.w(TAG, "click failed — gesture fallback disabled")
            return false
        }
        val bounds = startBounds
        if (!SemanticClickHelper.isValidTapBounds(bounds.left, bounds.top, bounds.right, bounds.bottom)) {
            VoxDebugLog.w(TAG, "click failed — invalid bounds $bounds")
            return false
        }
        val x = SemanticClickHelper.tapCenterX(bounds.left, bounds.right)
        val y = SemanticClickHelper.tapCenterY(bounds.top, bounds.bottom)
        val gestured = dispatchTapGesture(x, y)
        VoxDebugLog.i(TAG, "click ACTION_CLICK=false → gesture tap ($x,$y) → $gestured")
        return gestured
    }

    private fun tryActionClick(node: AccessibilityNodeInfo): Boolean {
        VoxActionMarker.markVoxAction()
        return runCatching { node.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)
    }

    private fun dispatchTapGesture(x: Float, y: Float): Boolean {
        VoxActionMarker.markVoxAction()
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(
            path,
            0,
            SemanticClickHelper.TAP_DURATION_MS,
        )
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        val ok = AtomicBoolean(false)
        val latch = CountDownLatch(1)
        val dispatched = dispatchGesture(
            gesture,
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    ok.set(true)
                    latch.countDown()
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    ok.set(false)
                    latch.countDown()
                }
            },
            null,
        )
        if (!dispatched) {
            VoxDebugLog.w(TAG, "dispatchGesture returned false (canPerformGestures?)")
            return false
        }
        latch.await(GESTURE_WAIT_MS, TimeUnit.MILLISECONDS)
        return ok.get()
    }

    fun performSetText(nodeId: Int, text: String): Boolean {
        VoxActionMarker.markVoxAction()
        val node = findNodeByDistilledId(nodeId) ?: return false
        return try {
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            }
            node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        } finally {
            node.recycle()
        }
    }

    fun performScrollForward(nodeId: Int): Boolean =
        performVerticalScroll(nodeId, down = true).ok

    fun performScrollBackward(nodeId: Int): Boolean =
        performVerticalScroll(nodeId, down = false).ok

    /**
     * Vertical scroll: prefer ACTION_SCROLL_DOWN/UP, then FORWARD/BACKWARD,
     * then a strictly vertical gesture swipe inside the node bounds.
     */
    fun performVerticalScroll(nodeId: Int, down: Boolean): VerticalScrollResult {
        VoxActionMarker.markVoxAction()
        val direction = if (down) {
            ScrollTargetPolicy.Direction.DOWN
        } else {
            ScrollTargetPolicy.Direction.UP
        }
        val node = findNodeByDistilledId(nodeId) ?: return VerticalScrollResult(
            ok = false,
            method = null,
        )
        return try {
            val bounds = Rect()
            node.getBoundsInScreen(bounds)
            val cls = node.className?.toString()?.substringAfterLast('.')
            reportHighlightBounds(
                left = bounds.left,
                top = bounds.top,
                right = bounds.right,
                bottom = bounds.bottom,
                packageName = node.packageName?.toString() ?: lastDistilledPackage,
                label = ActionStepLabel.scroll(),
            )

            val directional = if (down) {
                AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN
            } else {
                AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP
            }
            val hasDirectional = node.actionList.orEmpty().any { it.id == directional.id }
            if (hasDirectional &&
                runCatching { node.performAction(directional.id) }.getOrDefault(false)
            ) {
                val method = ScrollTargetPolicy.ScrollMethod.ACTION_DIRECTIONAL
                VoxDebugLog.i(
                    TAG,
                    ScrollTargetPolicy.diagnosticsLine(
                        selection = ScrollTargetPolicy.Selection(
                            id = nodeId,
                            cls = cls,
                            left = bounds.left,
                            top = bounds.top,
                            right = bounds.right,
                            bottom = bounds.bottom,
                            preferredMethod = method,
                        ),
                        direction = direction,
                        method = method,
                    ),
                )
                return VerticalScrollResult(ok = true, method = method)
            }

            val forwardBackId = if (down) {
                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            } else {
                AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            }
            if (runCatching { node.performAction(forwardBackId) }.getOrDefault(false)) {
                val method = ScrollTargetPolicy.ScrollMethod.ACTION_FORWARD_BACKWARD
                VoxDebugLog.i(
                    TAG,
                    ScrollTargetPolicy.diagnosticsLine(
                        selection = ScrollTargetPolicy.Selection(
                            id = nodeId,
                            cls = cls,
                            left = bounds.left,
                            top = bounds.top,
                            right = bounds.right,
                            bottom = bounds.bottom,
                            preferredMethod = method,
                        ),
                        direction = direction,
                        method = method,
                    ),
                )
                return VerticalScrollResult(ok = true, method = method)
            }

            val swipe = ScrollTargetPolicy.verticalSwipe(
                left = bounds.left,
                top = bounds.top,
                right = bounds.right,
                bottom = bounds.bottom,
                direction = direction,
            ) ?: return VerticalScrollResult(ok = false, method = null)
            val gestured = dispatchSwipeGesture(swipe)
            val method = ScrollTargetPolicy.ScrollMethod.GESTURE
            VoxDebugLog.i(
                TAG,
                ScrollTargetPolicy.diagnosticsLine(
                    selection = ScrollTargetPolicy.Selection(
                        id = nodeId,
                        cls = cls,
                        left = bounds.left,
                        top = bounds.top,
                        right = bounds.right,
                        bottom = bounds.bottom,
                        preferredMethod = method,
                    ),
                    direction = direction,
                    method = method,
                ) + " gestureOk=$gestured",
            )
            VerticalScrollResult(ok = gestured, method = method.takeIf { gestured })
        } finally {
            node.recycle()
        }
    }

    data class VerticalScrollResult(
        val ok: Boolean,
        val method: ScrollTargetPolicy.ScrollMethod?,
    )

    private fun dispatchSwipeGesture(swipe: ScrollTargetPolicy.VerticalSwipe): Boolean {
        VoxActionMarker.markVoxAction()
        val path = Path().apply {
            moveTo(swipe.startX, swipe.startY)
            lineTo(swipe.endX, swipe.endY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0, swipe.durationMs)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        val ok = AtomicBoolean(false)
        val latch = CountDownLatch(1)
        val dispatched = dispatchGesture(
            gesture,
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    ok.set(true)
                    latch.countDown()
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    ok.set(false)
                    latch.countDown()
                }
            },
            null,
        )
        if (!dispatched) {
            VoxDebugLog.w(TAG, "dispatchGesture swipe returned false (canPerformGestures?)")
            return false
        }
        latch.await(maxOf(GESTURE_WAIT_MS, swipe.durationMs + 500L), TimeUnit.MILLISECONDS)
        return ok.get()
    }

    fun currentScreenJson(): String {
        val selected = preferredRootSelection()
        if (selected == null) {
            return lastDistilledJson
        }
        val root = selected.root
        return try {
            distiller.distill(root).also {
                lastDistilledJson = it
                lastDistilledPackage = selected.packageName
                snapshotStale = false
            }
        } finally {
            root.recycle()
        }
    }

    /**
     * Distilled nodes from the preferred non-Vox application window
     * (same root used by clicks / [currentScreenJson]).
     */
    fun currentDistilledNodes(): List<ScreenDistiller.DistilledNode> {
        val selected = preferredRootSelection() ?: return emptyList()
        val root = selected.root
        return try {
            val nodes = distiller.distillNodes(root)
            lastDistilledJson = distiller.encode(nodes)
            lastDistilledPackage = selected.packageName
            snapshotStale = false
            VoxDebugLog.d(
                TAG,
                "distillNodes pkg=${selected.packageName ?: "?"} windows=${selected.windowCount} " +
                    "nodes≈${nodes.size}",
            )
            nodes
        } finally {
            root.recycle()
        }
    }

    /** Scenario snapshot with a larger node budget; never used for TTS. */
    fun scenarioNodes(): Pair<String?, List<ScreenDistiller.DistilledNode>> {
        val selected = preferredRootSelection() ?: return null to emptyList()
        val root = selected.root
        return try {
            selected.packageName to scenarioDistiller.distillNodes(root)
        } finally {
            root.recycle()
        }
    }

    /** Starts recording packages seen in window-state events. */
    fun startWindowTracking() {
        windowPackages.clear()
        trackingWindows = true
    }

    /** Stops recording and returns the packages seen since [startWindowTracking]. */
    fun stopWindowTracking(): Set<String> {
        trackingWindows = false
        return windowPackages.toSet().also { windowPackages.clear() }
    }

    /**
     * Uncapped browser evidence for [targetPackage]: omnibox, tab and window
     * titles, headings and WebView content. Never used for TTS.
     */
    fun pageEvidence(targetPackage: String): List<ScreenDistiller.DistilledNode> {
        val selected = preferredRootSelection(targetPackage) ?: return emptyList()
        val root = selected.root
        val out = ArrayList<ScreenDistiller.DistilledNode>(128)
        try {
            if (!selected.packageName.equals(targetPackage, ignoreCase = true)) return emptyList()
            root.window?.title?.toString()?.takeIf { it.isNotBlank() }?.let {
                out += ScreenDistiller.DistilledNode(id = 0, text = it.take(160), viewId = "window_title")
            }
            val budget = intArrayOf(PAGE_EVIDENCE_VISITS)
            collectPageEvidence(root, out, 0, budget)
        } finally {
            root.recycle()
        }
        return out
    }

    private fun collectPageEvidence(
        node: AccessibilityNodeInfo,
        out: MutableList<ScreenDistiller.DistilledNode>,
        depth: Int,
        budget: IntArray,
    ) {
        if (depth > PAGE_EVIDENCE_DEPTH || budget[0]-- <= 0) return
        val text = node.text?.toString()?.takeIf { it.isNotBlank() }
        val desc = node.contentDescription?.toString()?.takeIf { it.isNotBlank() }
        val pane = if (android.os.Build.VERSION.SDK_INT >= 28) node.paneTitle?.toString() else null
        val cls = node.className?.toString()?.substringAfterLast('.')
        val heading = android.os.Build.VERSION.SDK_INT >= 28 && node.isHeading
        if (text != null || desc != null || !pane.isNullOrBlank()) {
            val b = Rect()
            node.getBoundsInScreen(b)
            out += ScreenDistiller.DistilledNode(
                id = out.size + 1,
                text = (text ?: pane)?.take(160),
                desc = desc?.take(160),
                cls = cls,
                viewId = if (heading) "heading" else node.viewIdResourceName?.substringAfterLast('/'),
                editable = node.isEditable,
                packageName = node.packageName?.toString(),
                left = b.left,
                top = b.top,
                right = b.right,
                bottom = b.bottom,
            )
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            try {
                collectPageEvidence(child, out, depth + 1, budget)
            } finally {
                child.recycle()
            }
        }
    }

    fun lastSnapshotPackage(): String? {
        if (snapshotStale && !snapshotsActive()) {
            val selected = preferredRootSelection()
            if (selected != null) {
                lastDistilledPackage = selected.packageName
                selected.root.recycle()
                snapshotStale = false
            }
        }
        return lastDistilledPackage
    }

    fun interactiveWindowCount(): Int = windows?.size ?: 0

    /**
     * Explorer-mode snapshot: distilled interactive nodes plus password/checkable flags
     * from the live tree. When [targetPackage] is set, prefer that app's window so
     * SystemUI / IME never become the exploration root.
     */
    fun currentExplorerSnapshot(targetPackage: String? = null): ExplorerScreenSnapshot {
        val selected = preferredRootSelection(targetPackage)
            ?: return ExplorerScreenSnapshot(
                packageName = lastDistilledPackage,
                nodes = emptyList(),
                statusBarBottomPx = estimateStatusBarBottomPx(),
                navBarTopPx = estimateNavBarTopPx(),
            )
        val root = selected.root
        return try {
            val distilled = distiller.distillNodes(root)
            lastDistilledJson = distiller.encode(distilled)
            lastDistilledPackage = selected.packageName
            val flagIndex = collectExplorerFlags(root)
            val nodes = distilled.map { node ->
                val key = explorerFlagKey(
                    viewId = node.viewId,
                    text = node.text,
                    desc = node.desc,
                    left = node.left,
                    top = node.top,
                )
                val flags = flagIndex[key]
                ExplorerNode(
                    id = node.id,
                    text = node.text,
                    contentDescription = node.desc,
                    viewIdResourceName = node.viewId,
                    className = node.cls,
                    packageName = node.packageName ?: selected.packageName,
                    isClickable = node.clickable,
                    isEditable = node.editable,
                    isCheckable = flags?.isCheckable == true || node.checked != null,
                    isPassword = flags?.isPassword == true,
                    isScrollable = node.scrollable,
                    isLiveRegion = flags?.isLiveRegion == true,
                    isProgress = flags?.isProgress == true,
                    left = node.left,
                    top = node.top,
                    right = node.right,
                    bottom = node.bottom,
                )
            }
            val title = distilled.firstOrNull { !it.text.isNullOrBlank() && !it.clickable }?.text
                ?: distilled.firstOrNull()?.text.orEmpty()
            ExplorerScreenSnapshot(
                packageName = selected.packageName,
                title = title.orEmpty(),
                activityHint = selected.packageName.orEmpty(),
                nodes = nodes,
                statusBarBottomPx = estimateStatusBarBottomPx(),
                navBarTopPx = estimateNavBarTopPx(),
            )
        } finally {
            root.recycle()
        }
    }

    /**
     * Explorer-safe click: semantic ACTION_CLICK (+ parent walk) only.
     * Never falls back to a blind coordinate [dispatchGesture] — rematch misses and
     * system-bar bounds must not pull down SystemUI.
     */
    fun performExplorerClick(nodeId: Int, targetPackage: String? = null): Boolean {
        VoxActionMarker.markVoxAction()
        val node = findNodeByDistilledId(nodeId, preferredPackage = targetPackage)
        if (node == null) {
            VoxDebugLog.w(TAG, "explorer click rematch miss id=$nodeId — no gesture fallback")
            return false
        }
        return try {
            val nodePkg = node.packageName?.toString()
            if (
                !targetPackage.isNullOrBlank() &&
                (nodePkg.isNullOrBlank() || !nodePkg.equals(targetPackage, ignoreCase = true))
            ) {
                VoxDebugLog.w(
                    TAG,
                    "explorer click refused — node pkg=$nodePkg target=$targetPackage",
                )
                return false
            }
            val bounds = Rect()
            node.getBoundsInScreen(bounds)
            val statusBottom = estimateStatusBarBottomPx()
            val navTop = estimateNavBarTopPx()
            if (
                ru.vox.feature.a11y.explorer.ExplorerActionGuard.isInSystemBarBounds(
                    top = bounds.top,
                    bottom = bounds.bottom,
                    statusBarBottomPx = statusBottom,
                    navBarTopPx = navTop,
                )
            ) {
                VoxDebugLog.w(
                    TAG,
                    "explorer click refused — system bar bounds $bounds",
                )
                return false
            }
            clickWithFallbacks(node, allowGestureFallback = false)
        } finally {
            node.recycle()
        }
    }

    enum class ScenarioNodeAction {
        CLICK, CLICK_SELF, LONG_CLICK, SET_TEXT, STEP_FORWARD, STEP_BACKWARD,
        TAP, LONG_PRESS, PASTE, FOCUS, LONG_PRESS_GESTURE,
    }

    /**
     * Scenario-mode action on [expected] inside [targetPackage]. The live node is
     * re-matched by content and position, so a shifted distilled id cannot hit
     * another control. No coordinate gesture fallback.
     */
    fun performScenarioAction(
        expected: ScreenDistiller.DistilledNode,
        targetPackage: String,
        action: ScenarioNodeAction,
        text: String = "",
    ): Boolean {
        VoxActionMarker.markVoxAction(durationMs = SCENARIO_ACTION_GRACE_MS)
        val selected = preferredRootSelection() ?: return false
        val root = selected.root
        try {
            if (!selected.packageName.equals(targetPackage, ignoreCase = true)) return false
            val target = ScenarioNodeRematch.find(expected, scenarioDistiller.distillNodes(root))
                ?: ScenarioNodeRematch.find(expected, distiller.distillNodes(root))
            if (target == null) {
                VoxDebugLog.w(TAG, "scenario action refused — target changed")
                return false
            }
            val node = findMatching(root, target) ?: return false
            try {
                val nodePkg = node.packageName?.toString()
                if (!nodePkg.equals(targetPackage, ignoreCase = true)) return false
                return when (action) {
                    ScenarioNodeAction.CLICK ->
                        if (!node.isClickable && ToggleSetPolicy.timeOf(target) != null &&
                            clickableAncestorIsToggle(node)
                        ) {
                            false
                        } else {
                            clickWithFallbacks(node, allowGestureFallback = false)
                        }
                    ScenarioNodeAction.CLICK_SELF -> clickWithFallbacks(
                        node,
                        allowGestureFallback = false,
                        allowParentWalk = false,
                    )
                    ScenarioNodeAction.LONG_CLICK -> longClickSelfOrParent(node)
                    ScenarioNodeAction.SET_TEXT -> {
                        if (!node.isEditable) return false
                        val args = Bundle().apply {
                            putCharSequence(
                                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                                text,
                            )
                        }
                        node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                    }
                    ScenarioNodeAction.STEP_FORWARD ->
                        stepPickerNode(node, AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                    ScenarioNodeAction.STEP_BACKWARD ->
                        stepPickerNode(node, AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
                    ScenarioNodeAction.TAP -> clickWithFallbacks(node, allowGestureFallback = true)
                    ScenarioNodeAction.LONG_PRESS -> longClickSelfOrParent(node) || longPressGesture(node)
                    ScenarioNodeAction.LONG_PRESS_GESTURE -> longPressGesture(node)
                    ScenarioNodeAction.FOCUS ->
                        node.isEditable && (node.isFocused || node.performAction(AccessibilityNodeInfo.ACTION_FOCUS))
                    ScenarioNodeAction.PASTE -> {
                        if (!node.isEditable) return false
                        if (!node.isFocused) node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                        val length = node.text?.length ?: 0
                        if (length > 0) {
                            val sel = Bundle().apply {
                                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 0)
                                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, length)
                            }
                            node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, sel)
                        }
                        node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
                    }
                }
            } finally {
                if (node !== root) node.recycle()
            }
        } finally {
            root.recycle()
        }
    }

    /** True when a Vox application window (not action chrome) is the active window. */
    fun isOwnAppWindowActive(): Boolean {
        val windowList = windows ?: return false
        for (window in windowList) {
            if (window.type != android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION) continue
            if (!window.isActive && !window.isFocused) continue
            val root = window.root ?: continue
            val pkg = root.packageName?.toString()
            root.recycle()
            if (isOwnPackage(pkg)) return true
        }
        return false
    }

    private fun clickableAncestorIsToggle(start: AccessibilityNodeInfo): Boolean {
        var parent = start.parent
        var depth = 0
        try {
            while (parent != null && depth < SemanticClickHelper.MAX_PARENT_WALK) {
                if (parent.isClickable) {
                    return parent.isCheckable ||
                        ScreenDistiller.isToggleClass(parent.className?.toString()?.substringAfterLast('.'))
                }
                val next = parent.parent
                parent.recycle()
                parent = next
                depth++
            }
        } finally {
            parent?.recycle()
        }
        return false
    }

    private fun stepPickerNode(node: AccessibilityNodeInfo, action: Int): Boolean {
        if (node.performAction(action)) return true
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            try {
                if (child.isScrollable && child.performAction(action)) return true
            } finally {
                child.recycle()
            }
        }
        return false
    }

    private fun longPressGesture(node: AccessibilityNodeInfo): Boolean {
        val b = Rect()
        node.getBoundsInScreen(b)
        if (!SemanticClickHelper.isValidTapBounds(b.left, b.top, b.right, b.bottom)) return false
        val x = SemanticClickHelper.tapCenterX(b.left, b.right)
        val y = SemanticClickHelper.tapCenterY(b.top, b.bottom)
        return dispatchSwipeGesture(ScrollTargetPolicy.VerticalSwipe(x, y, x, y, LONG_PRESS_MS))
    }

    private fun longClickSelfOrParent(start: AccessibilityNodeInfo): Boolean {
        if (start.isLongClickable) {
            return start.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)
        }
        var parent = start.parent
        var depth = 0
        try {
            while (parent != null && depth < SemanticClickHelper.MAX_PARENT_WALK) {
                if (!SemanticClickHelper.shouldContinueParentWalk(depth, parent.className?.toString())) {
                    return false
                }
                if (parent.isLongClickable) {
                    return parent.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)
                }
                val next = parent.parent
                parent.recycle()
                parent = next
                depth++
            }
        } finally {
            parent?.recycle()
        }
        return false
    }

    private fun estimateStatusBarBottomPx(): Int {
        val resId = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (resId > 0) resources.getDimensionPixelSize(resId) else 0
    }

    private fun estimateNavBarTopPx(): Int {
        val resId = resources.getIdentifier("navigation_bar_height", "dimen", "android")
        if (resId <= 0) return Int.MAX_VALUE
        val navH = resources.getDimensionPixelSize(resId)
        if (navH <= 0) return Int.MAX_VALUE
        val screenH = resources.displayMetrics.heightPixels
        return (screenH - navH).coerceAtLeast(0)
    }

    private data class ExplorerFlags(
        val isPassword: Boolean,
        val isCheckable: Boolean,
        val isLiveRegion: Boolean,
        val isProgress: Boolean,
    )

    private fun explorerFlagKey(
        viewId: String?,
        text: String?,
        desc: String?,
        left: Int?,
        top: Int?,
    ): String = listOf(
        viewId.orEmpty(),
        text.orEmpty(),
        desc.orEmpty(),
        (left ?: 0).toString(),
        (top ?: 0).toString(),
    ).joinToString("|")

    private fun collectExplorerFlags(
        root: AccessibilityNodeInfo,
    ): Map<String, ExplorerFlags> {
        val out = linkedMapOf<String, ExplorerFlags>()
        fun walk(node: AccessibilityNodeInfo, depth: Int, inLiveRegion: Boolean = false) {
            if (out.size >= 120 || depth > 24) return
            val snap = ScreenDistiller.NodeSnapshot.from(node)
            val ownLive = node.liveRegion != android.view.View.ACCESSIBILITY_LIVE_REGION_NONE
            val live = ownLive || (inLiveRegion && !node.isClickable && !node.isScrollable)
            if (snap.isVisibleToUser) {
                val key = explorerFlagKey(
                    viewId = snap.viewIdResourceName?.substringAfterLast('/'),
                    text = snap.spokenText()?.take(120),
                    desc = snap.contentDescription?.take(120),
                    left = snap.left,
                    top = snap.top,
                )
                out[key] = ExplorerFlags(
                    isPassword = node.isPassword,
                    isCheckable = snap.isCheckable,
                    isLiveRegion = live,
                    isProgress = node.rangeInfo != null,
                )
            }
            for (i in 0 until node.childCount) {
                if (out.size >= 120) return
                val child = node.getChild(i) ?: continue
                try {
                    walk(child, depth + 1, ownLive || inLiveRegion)
                } finally {
                    child.recycle()
                }
            }
        }
        walk(root, 0)
        return out
    }

    /** Global Back — used by [AppNavigationRecovery] and `ui_action navigate_back`. */
    fun performGlobalBack(): Boolean {
        VoxActionMarker.markVoxAction()
        val ok = performGlobalAction(GLOBAL_ACTION_BACK)
        VoxDebugLog.i(AppNavigationRecovery.LOG_TAG, "global_back → $ok")
        return ok
    }

    /** Global Home — prelude to clean app relaunch. */
    fun performGlobalHome(): Boolean {
        VoxActionMarker.markVoxAction()
        val ok = performGlobalAction(GLOBAL_ACTION_HOME)
        VoxDebugLog.i(AppNavigationRecovery.LOG_TAG, "global_home → $ok")
        return ok
    }

    /** Opens the notification shade for media-notification scenarios / cleanup. */
    fun performGlobalNotifications(): Boolean {
        VoxActionMarker.markVoxAction()
        val ok = performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
        VoxDebugLog.i(TAG, "global_notifications → $ok")
        return ok
    }

    /** Opens quick settings / Control Center. */
    fun performGlobalQuickSettings(): Boolean {
        VoxActionMarker.markVoxAction(durationMs = SCENARIO_ACTION_GRACE_MS)
        val ok = performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
        VoxDebugLog.i(TAG, "global_quick_settings → $ok")
        return ok
    }

    /** Swipe down from the top-right edge, which opens the HyperOS Control Center. */
    fun performControlCenterGesture(): Boolean {
        val m = resources.displayMetrics
        if (m.widthPixels <= 1 || m.heightPixels <= 1) return false
        VoxActionMarker.markVoxAction(durationMs = SCENARIO_ACTION_GRACE_MS)
        val x = m.widthPixels * 0.85f
        val ok = dispatchSwipeGesture(
            ScrollTargetPolicy.VerticalSwipe(x, 1f, x, m.heightPixels * 0.5f, 300L),
        )
        VoxDebugLog.i(TAG, "control_center_gesture → $ok")
        return ok
    }

    /** Opens Recents / Overview for verified app close after Explorer / Scenarios. */
    fun performGlobalRecents(): Boolean {
        VoxActionMarker.markVoxAction(durationMs = SCENARIO_ACTION_GRACE_MS)
        val ok = performGlobalAction(GLOBAL_ACTION_RECENTS)
        VoxDebugLog.i(TAG, "global_recents → $ok")
        return ok
    }

    /** Dismisses the shade (API 31+) or falls back to Back. */
    fun dismissNotificationShade(): Boolean {
        VoxActionMarker.markVoxAction()
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            val ok = performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
            VoxDebugLog.i(TAG, "dismiss_notification_shade → $ok")
            if (ok) return true
        }
        return performGlobalBack()
    }

    data class MediaWindowProbe(
        val packageName: String?,
        val type: Int,
        val isPip: Boolean,
        val layer: Int,
        val width: Int,
        val height: Int,
    )

    /** Lightweight window inventory for PiP / mini-player cleanup. */
    fun probeMediaWindows(): List<MediaWindowProbe> {
        val list = windows ?: return emptyList()
        val out = ArrayList<MediaWindowProbe>(list.size)
        for (window in list) {
            val bounds = Rect()
            runCatching { window.getBoundsInScreen(bounds) }
            val root = runCatching { window.root }.getOrNull()
            val pkg = root?.packageName?.toString()
            runCatching { root?.recycle() }
            out += MediaWindowProbe(
                packageName = pkg,
                type = window.type,
                isPip = runCatching { window.isInPictureInPictureMode }.getOrDefault(false),
                layer = window.layer,
                width = bounds.width().coerceAtLeast(0),
                height = bounds.height().coerceAtLeast(0),
            )
        }
        return out
    }

    /**
     * Distills nodes from windows belonging to [packageName], or from system /
     * notification windows when [systemShade] is true.
     */
    fun distillPackageOrShadeNodes(
        packageName: String? = null,
        systemShade: Boolean = false,
    ): List<ScreenDistiller.DistilledNode> {
        val list = windows ?: return emptyList()
        val collected = ArrayList<ScreenDistiller.DistilledNode>(64)
        var nextId = 1
        for (window in list) {
            val isSystem = window.type == AccessibilityWindowInfo.TYPE_SYSTEM
            if (systemShade && !isSystem) continue
            val root = runCatching { window.root }.getOrNull() ?: continue
            try {
                val pkg = root.packageName?.toString()
                if (!systemShade && packageName != null &&
                    !pkg.equals(packageName, ignoreCase = true)
                ) {
                    continue
                }
                val nodes = distiller.distillNodes(root)
                for (node in nodes) {
                    collected += node.copy(id = nextId++)
                }
            } finally {
                runCatching { root.recycle() }
            }
        }
        return collected
    }

    /** Nodes from HyperOS / AOSP Control Center windows (`miui.systemui.plugin`, SystemUI). */
    fun distillControlCenterNodes(): List<ScreenDistiller.DistilledNode> {
        val list = windows ?: return emptyList()
        val collected = ArrayList<ScreenDistiller.DistilledNode>(64)
        var nextId = 1
        for (window in list) {
            val root = runCatching { window.root }.getOrNull() ?: continue
            try {
                val pkg = root.packageName?.toString().orEmpty()
                if (!isControlCenterPackage(pkg)) continue
                val nodes = scenarioDistiller.distillNodes(root)
                for (node in nodes) {
                    collected += node.copy(id = nextId++)
                }
            } finally {
                runCatching { root.recycle() }
            }
        }
        return collected
    }

    /** Clicks a matched control inside a Control Center window. */
    fun clickControlCenterNode(expected: ScreenDistiller.DistilledNode): Boolean {
        VoxActionMarker.markVoxAction(durationMs = SCENARIO_ACTION_GRACE_MS)
        for (window in windows.orEmpty()) {
            val root = window.root ?: continue
            try {
                if (!isControlCenterPackage(root.packageName?.toString().orEmpty())) continue
                val target = ScenarioNodeRematch.find(expected, scenarioDistiller.distillNodes(root)) ?: continue
                val node = findMatching(root, target) ?: continue
                return try {
                    clickWithFallbacks(node, allowGestureFallback = false)
                } finally {
                    if (node !== root) node.recycle()
                }
            } finally {
                root.recycle()
            }
        }
        return false
    }

    private fun isControlCenterPackage(packageName: String): Boolean {
        val pkg = packageName.lowercase()
        return pkg == "com.android.systemui" ||
            pkg == "miui.systemui.plugin" ||
            pkg == "com.miui.systemui" ||
            pkg.startsWith("miui.systemui")
    }

    /** Raw Recents / Overview tree from the launcher host (HyperOS `com.miui.home`). */
    fun recentsSnapshot(defaultHome: String? = null): RecentsSnapshot {
        val metrics = resources.displayMetrics
        val windowList = windows.orEmpty().sortedByDescending { it.layer }
        var best: RecentsSnapshot? = null
        var bestScore = -1
        for (window in windowList) {
            if (window.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY ||
                window.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD
            ) {
                continue
            }
            val root = runCatching { window.root }.getOrNull() ?: continue
            try {
                val pkg = root.packageName?.toString()
                if (isOwnPackage(pkg) || !RecentsHosts.isHost(pkg, defaultHome)) continue
                val out = ArrayList<RecentsNode>(128)
                collectRecents(root, null, pkg, out, 0)
                val snap = RecentsSnapshot(pkg, out, metrics.widthPixels, metrics.heightPixels)
                val hasOverview = out.any { n ->
                    val id = n.viewId.orEmpty().lowercase()
                    id.contains("recent") || id.contains("overview") || id.contains("task")
                }
                val launcher = pkg != "com.android.systemui"
                if (hasOverview && launcher) return snap
                val score = out.size + (if (hasOverview) 10_000 else 0) + (if (launcher) 1_000 else 0)
                if (score > bestScore) {
                    best = snap
                    bestScore = score
                }
            } finally {
                runCatching { root.recycle() }
            }
        }
        return best ?: RecentsSnapshot.EMPTY
    }

    private fun collectRecents(
        node: AccessibilityNodeInfo,
        parentId: Int?,
        host: String?,
        out: MutableList<RecentsNode>,
        depth: Int,
    ) {
        if (out.size >= RECENTS_NODE_LIMIT || depth > RECENTS_DEPTH_LIMIT) return
        if (!node.isVisibleToUser && depth > 0) return
        val bounds = Rect()
        node.getBoundsInScreen(bounds)
        val id = out.size + 1
        val actions = node.actionList.orEmpty().mapNotNull { a ->
            val dismiss = a.id == AccessibilityNodeInfo.ACTION_DISMISS
            val label = a.label?.toString()?.takeIf { it.isNotBlank() }
            if (dismiss || label != null) RecentsAction(a.id, label, dismiss) else null
        }
        out += RecentsNode(
            id = id,
            parentId = parentId,
            text = node.text?.toString()?.take(120),
            desc = recentsDesc(node),
            cls = node.className?.toString()?.substringAfterLast('.'),
            viewId = node.viewIdResourceName?.substringAfterLast('/'),
            hostPackage = host,
            clickable = node.isClickable,
            scrollable = node.isScrollable,
            left = bounds.left,
            top = bounds.top,
            right = bounds.right,
            bottom = bounds.bottom,
            actions = actions,
        )
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            try {
                collectRecents(child, id, host, out, depth + 1)
            } finally {
                child.recycle()
            }
        }
    }

    /** Content description, or the task description some launchers expose elsewhere. */
    private fun recentsDesc(node: AccessibilityNodeInfo): String? {
        val desc = node.contentDescription?.toString()
        if (!desc.isNullOrBlank()) return desc.take(120)
        val extra = node.tooltipText ?: node.stateDescription ?: node.paneTitle
        return extra?.toString()?.take(120) ?: desc
    }

    /** Performs [actionId] on the live Recents node matching [target]. */
    fun performRecentsAction(target: RecentsNode, actionId: Int): Boolean {
        VoxActionMarker.markVoxAction(durationMs = SCENARIO_ACTION_GRACE_MS)
        for (window in windows.orEmpty()) {
            val root = runCatching { window.root }.getOrNull() ?: continue
            try {
                if (!root.packageName?.toString().equals(target.hostPackage, ignoreCase = true)) continue
                val node = findRecents(root, target, 0) ?: continue
                return try {
                    node.performAction(actionId)
                } finally {
                    if (node !== root) node.recycle()
                }
            } finally {
                root.recycle()
            }
        }
        return false
    }

    private fun findRecents(node: AccessibilityNodeInfo, target: RecentsNode, depth: Int): AccessibilityNodeInfo? {
        if (depth > RECENTS_DEPTH_LIMIT) return null
        val b = Rect()
        node.getBoundsInScreen(b)
        if (b.left == target.left && b.top == target.top && b.right == target.right &&
            b.bottom == target.bottom &&
            node.viewIdResourceName?.substringAfterLast('/') == target.viewId &&
            node.text?.toString()?.take(120) == target.text &&
            recentsDesc(node) == target.desc
        ) {
            return node
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findRecents(child, target, depth + 1)
            if (found != null) {
                if (found !== child) child.recycle()
                return found
            }
            child.recycle()
        }
        return null
    }

    /** Swipe used to throw a single Recents task card off screen. */
    fun performRecentsSwipe(startX: Int, startY: Int, endX: Int, endY: Int): Boolean {
        if (startX < 0 || startY < 0 || endX < 0 || endY < 0) return false
        VoxActionMarker.markVoxAction(durationMs = SCENARIO_ACTION_GRACE_MS)
        val ok = dispatchSwipeGesture(
            ScrollTargetPolicy.VerticalSwipe(
                startX = startX.toFloat(),
                startY = startY.toFloat(),
                endX = endX.toFloat(),
                endY = endY.toFloat(),
                durationMs = 220L,
            ),
        )
        VoxDebugLog.i(TAG, "recents_swipe → $ok")
        return ok
    }

    /** Clicks a node inside the notification shade. */
    fun clickWindowNode(expected: ScreenDistiller.DistilledNode, packageName: String): Boolean {
        VoxActionMarker.markVoxAction(durationMs = SCENARIO_ACTION_GRACE_MS)
        for (window in windows.orEmpty()) {
            val root = runCatching { window.root }.getOrNull() ?: continue
            try {
                if (window.type != AccessibilityWindowInfo.TYPE_SYSTEM) continue
                val live = distiller.distillNodes(root)
                val target = ScenarioNodeRematch.find(expected, live) ?: continue
                val node = findMatching(root, target) ?: continue
                return try {
                    VoxDebugLog.d(TAG, "shade click for $packageName")
                    clickWithFallbacks(node, allowGestureFallback = false)
                } finally {
                    if (node !== root) node.recycle()
                }
            } finally {
                root.recycle()
            }
        }
        return false
    }

    fun foregroundApplicationPackage(): String? {
        val list = windows ?: return lastDistilledPackage
        var best: AccessibilityWindowInfo? = null
        for (window in list) {
            if (window.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
            if (runCatching { window.isInPictureInPictureMode }.getOrDefault(false)) continue
            if (best == null || window.layer > best.layer) best = window
        }
        val root = best?.root ?: return lastDistilledPackage
        return try {
            root.packageName?.toString()
        } finally {
            runCatching { root.recycle() }
        }
    }

    /**
     * Prefer a non-Vox window root so the overlay never becomes the "current screen".
     * Ranks by application type, then layer; skips empty trees when a richer window exists.
     */
    private fun preferredRoot(): AccessibilityNodeInfo? = preferredRootSelection()?.root

    private data class RootSelection(
        val root: AccessibilityNodeInfo,
        val packageName: String?,
        val windowCount: Int,
    )

    private fun preferredRootSelection(targetPackage: String? = null): RootSelection? {
        val windowList = windows
        val windowCount = windowList?.size ?: 0
        if (!windowList.isNullOrEmpty()) {
            data class Probed(
                val window: AccessibilityWindowInfo,
                val packageName: String?,
                val hasContentHint: Boolean,
                val nodeCountHint: Int,
            )
            val probed = mutableListOf<Probed>()
            for (window in windowList) {
                val title = window.title
                if (AccessibilityWindowPicker.isVoxActionOverlayTitle(title)) continue
                val root = window.root ?: continue
                val pkg = root.packageName?.toString()
                val nodeCount = estimateNodeCount(root)
                val hint = nodeCount > 0 || hasLikelyContent(root)
                root.recycle()
                if (isOwnPackage(pkg)) continue
                probed += Probed(window, pkg, hint, nodeCount)
            }
            // Explorer containment: prefer the exact target app window when present.
            if (!targetPackage.isNullOrBlank()) {
                val targetIdx = probed.indexOfFirst {
                    it.packageName.equals(targetPackage, ignoreCase = true) && it.hasContentHint
                }.takeIf { it >= 0 }
                    ?: probed.indexOfFirst {
                        it.packageName.equals(targetPackage, ignoreCase = true)
                    }.takeIf { it >= 0 }
                if (targetIdx != null) {
                    val match = probed[targetIdx]
                    val root = match.window.root
                    if (root != null) {
                        return RootSelection(root, match.packageName, windowCount)
                    }
                }
            }
            val bestId = AccessibilityWindowPicker.pickBest(
                probed.mapIndexed { index, item ->
                    AccessibilityWindowPicker.Candidate(
                        id = index,
                        type = item.window.type,
                        layer = item.window.layer,
                        packageName = item.packageName,
                        hasContent = item.hasContentHint,
                        nodeCountHint = item.nodeCountHint,
                    )
                },
                ownPackage = this.packageName ?: OWN_PACKAGE,
            )?.id
            if (bestId != null) {
                val best = probed[bestId]
                // Re-acquire root after probe — distillNodes recycles children.
                val root = best.window.root
                if (root != null) {
                    return RootSelection(root, best.packageName, windowCount)
                }
            }
        }
        val active = rootInActiveWindow ?: return null
        if (isOwnPackage(active.packageName?.toString())) {
            active.recycle()
            return null
        }
        return RootSelection(active, active.packageName?.toString(), windowCount)
    }

    private fun hasLikelyContent(root: AccessibilityNodeInfo): Boolean {
        if (!root.text.isNullOrBlank() || !root.contentDescription.isNullOrBlank()) return true
        if (!root.hintText.isNullOrBlank()) return true
        if (android.os.Build.VERSION.SDK_INT >= 28 && !root.paneTitle.isNullOrBlank()) return true
        if (android.os.Build.VERSION.SDK_INT >= 30 && !root.stateDescription.isNullOrBlank()) return true
        return root.childCount > 0
    }

    /** Bounded DFS count so HyperOS islands (~3 nodes) lose to richer app trees. */
    private fun estimateNodeCount(root: AccessibilityNodeInfo, limit: Int = 24): Int {
        var count = 0
        fun walk(node: AccessibilityNodeInfo) {
            if (count >= limit) return
            count += 1
            for (i in 0 until node.childCount) {
                if (count >= limit) return
                val child = node.getChild(i) ?: continue
                try {
                    walk(child)
                } finally {
                    child.recycle()
                }
            }
        }
        walk(root)
        return count
    }

    private fun isOwnPackage(packageName: String?): Boolean {
        if (packageName.isNullOrBlank()) return false
        return packageName == this.packageName || packageName == OWN_PACKAGE
    }

    private fun findNodeByDistilledId(
        nodeId: Int,
        preferredPackage: String? = null,
    ): AccessibilityNodeInfo? {
        val selected = preferredRootSelection(preferredPackage) ?: return null
        val root = selected.root
        val snapshots = distiller.distillNodes(root)
        val target = snapshots.firstOrNull { it.id == nodeId }
        if (target == null) {
            root.recycle()
            return null
        }
        val match = findMatching(root, target)
        if (match == null) {
            root.recycle()
            return null
        }
        if (match !== root) {
            root.recycle()
        }
        return match
    }

    private fun findMatching(
        node: AccessibilityNodeInfo,
        target: ScreenDistiller.DistilledNode,
    ): AccessibilityNodeInfo? {
        val snap = ScreenDistiller.NodeSnapshot.from(node)
        val cls = snap.className?.substringAfterLast('.')
        val viewId = snap.viewIdResourceName?.substringAfterLast('/')
        // DistilledNode.text is spokenText() (may be contentDescription when text is empty).
        // Comparing raw snap.text would miss Telegram mic/Send and similar controls.
        if (
            NodeRematchPolicy.matches(
                liveSpoken = snap.spokenText()?.take(120)?.ifBlank { null },
                liveContentDescription = snap.contentDescription?.take(120)?.ifBlank { null },
                liveClassSimple = cls,
                liveViewIdSimple = viewId,
                liveClickable = snap.isClickable,
                liveEditable = snap.isEditable,
                liveLeft = snap.left,
                liveTop = snap.top,
                liveRight = snap.right,
                liveBottom = snap.bottom,
                target = target,
            )
        ) {
            return node
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findMatching(child, target)
            if (found != null) {
                if (found !== child) child.recycle()
                return found
            }
            child.recycle()
        }
        return null
    }

    companion object {
        private const val TAG = "A11y"
        const val DEBOUNCE_MS = 300L
        private const val GESTURE_WAIT_MS = 800L
        private const val LONG_PRESS_MS = 900L
        private const val SCENARIO_MAX_NODES = 300
        private const val SCENARIO_ACTION_GRACE_MS = 2_000L
        const val OWN_PACKAGE = "ru.vox.assistant"
        private const val VISION_PROBE_LIMIT = 400
        private const val VISION_PROBE_MAX_DEPTH = 40
        private const val VISION_TAP_PAD_PX = 8
        private const val PAGE_EVIDENCE_VISITS = 1_500
        private const val PAGE_EVIDENCE_DEPTH = 60
        private const val RECENTS_NODE_LIMIT = 400
        private const val RECENTS_DEPTH_LIMIT = 30

        @Volatile
        var instance: VoxAccessibilityService? = null
            private set
    }
}
