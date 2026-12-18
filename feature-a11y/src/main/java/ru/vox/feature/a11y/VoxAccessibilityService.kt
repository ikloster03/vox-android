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
    private var debounceRunnable: Runnable? = null

    @Volatile
    var lastDistilledJson: String = "[]"
        private set

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        VoxDebugLog.i(TAG, "onServiceConnected")
        TalkBackBridge.announce(this, "Сервис доступности Vox подключён")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val eventPackage = event.packageName?.toString()
        if (isOwnPackage(eventPackage)) {
            // Ignore overlay / own-UI events so we don't overwrite the underlying app snapshot.
            return
        }
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
            -> scheduleDistill()
        }
    }

    override fun onInterrupt() {
        debounceRunnable?.let { mainHandler.removeCallbacks(it) }
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    private fun scheduleDistill() {
        debounceRunnable?.let { mainHandler.removeCallbacks(it) }
        val runnable = Runnable {
            val root = preferredRoot()
            if (root == null) {
                VoxDebugLog.d(TAG, "snapshot skipped (own overlay or no root); keeping previous")
                return@Runnable
            }
            try {
                lastDistilledJson = distiller.distill(root)
                val nodeCount = Regex(""""id"\s*:""").findAll(lastDistilledJson).count()
                VoxDebugLog.d(TAG, "snapshot nodes≈$nodeCount bytes=${lastDistilledJson.length}")
            } finally {
                root.recycle()
            }
        }
        debounceRunnable = runnable
        mainHandler.postDelayed(runnable, DEBOUNCE_MS)
    }

    fun performSemanticClick(nodeId: Int): Boolean {
        val node = findNodeByDistilledId(nodeId) ?: return false
        return try {
            clickWithFallbacks(node)
        } finally {
            node.recycle()
        }
    }

    /**
     * 1) ACTION_CLICK on the node
     * 2) walk clickable parents (skip RecyclerView / ListView)
     * 3) short gesture tap at the center of [boundsInScreen]
     */
    private fun clickWithFallbacks(start: AccessibilityNodeInfo): Boolean {
        if (tryActionClick(start)) {
            VoxDebugLog.d(TAG, "click ACTION_CLICK ok")
            return true
        }

        var parent = start.parent
        var depth = 0
        try {
            while (parent != null && depth < SemanticClickHelper.MAX_PARENT_WALK) {
                val parentCls = parent.className?.toString()
                if (!SemanticClickHelper.shouldContinueParentWalk(depth, parentCls)) {
                    VoxDebugLog.d(TAG, "click parent walk stop at depth=$depth cls=$parentCls")
                    break
                }
                if (parent.isClickable && tryActionClick(parent)) {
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

        val bounds = Rect()
        start.getBoundsInScreen(bounds)
        if (!SemanticClickHelper.isValidTapBounds(bounds.left, bounds.top, bounds.right, bounds.bottom)) {
            VoxDebugLog.w(TAG, "click failed — invalid bounds $bounds")
            return false
        }
        val x = SemanticClickHelper.tapCenterX(bounds.left, bounds.right)
        val y = SemanticClickHelper.tapCenterY(bounds.top, bounds.bottom)
        val gestured = dispatchTapGesture(x, y)
        VoxDebugLog.i(TAG, "click gesture tap ($x,$y) → $gestured")
        return gestured
    }

    private fun tryActionClick(node: AccessibilityNodeInfo): Boolean =
        runCatching { node.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)

    private fun dispatchTapGesture(x: Float, y: Float): Boolean {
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

    fun performScrollForward(nodeId: Int): Boolean {
        val node = findNodeByDistilledId(nodeId) ?: return false
        return try {
            node.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
        } finally {
            node.recycle()
        }
    }

    fun currentScreenJson(): String {
        val root = preferredRoot()
        if (root == null) {
            return lastDistilledJson
        }
        return try {
            distiller.distill(root).also { lastDistilledJson = it }
        } finally {
            root.recycle()
        }
    }

    /**
     * Prefer a non-Vox window root so the overlay never becomes the "current screen".
     */
    private fun preferredRoot(): AccessibilityNodeInfo? {
        val windowList = windows
        if (!windowList.isNullOrEmpty()) {
            val ranked = windowList.sortedByDescending { windowTypePriority(it.type) }
            for (window in ranked) {
                val root = window.root ?: continue
                val pkg = root.packageName?.toString()
                if (isOwnPackage(pkg)) {
                    root.recycle()
                    continue
                }
                return root
            }
        }
        val active = rootInActiveWindow ?: return null
        if (isOwnPackage(active.packageName?.toString())) {
            active.recycle()
            return null
        }
        return active
    }

    private fun windowTypePriority(type: Int): Int = when (type) {
        AccessibilityWindowInfo.TYPE_APPLICATION -> 3
        AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER -> 2
        AccessibilityWindowInfo.TYPE_SYSTEM -> 1
        else -> 0
    }

    private fun isOwnPackage(packageName: String?): Boolean {
        if (packageName.isNullOrBlank()) return false
        return packageName == this.packageName || packageName == OWN_PACKAGE
    }

    private fun findNodeByDistilledId(nodeId: Int): AccessibilityNodeInfo? {
        val root = preferredRoot() ?: return null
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
        val matches =
            snap.text == target.text &&
                snap.contentDescription == target.desc &&
                cls == target.cls &&
                viewId == target.viewId &&
                snap.isClickable == target.clickable &&
                snap.isEditable == target.editable

        if (matches) return node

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
        const val OWN_PACKAGE = "ru.vox.assistant"

        @Volatile
        var instance: VoxAccessibilityService? = null
            private set
    }
}
