package ru.vox.assistant.data.explorer

import android.content.Context
import ru.vox.assistant.device.AppLauncher
import ru.vox.core.debug.VoxDebugLog
import ru.vox.feature.a11y.VoxAccessibilityService
import ru.vox.feature.a11y.VoxActionMarker
import ru.vox.feature.a11y.explorer.ExplorerScreenSnapshot
import ru.vox.feature.a11y.explorer.ExplorerTreeDriver

/**
 * Live [ExplorerTreeDriver] backed by [VoxAccessibilityService].
 * Clicks use the explorer-safe path (no blind status-bar gesture fallback).
 */
class AccessibilityExplorerDriver(
    private val appContext: Context,
    private val targetPackage: String,
    /** The engine owns settle waits; this is only a fallback when they are disabled. */
    private val settleMs: Long = 0L,
    private val serviceProvider: () -> VoxAccessibilityService? = {
        VoxAccessibilityService.instance
    },
    private val openAppFn: (Context, String) -> Boolean = { ctx, pkg ->
        AppLauncher.relaunchClean(ctx, pkg).ok
    },
) : ExplorerTreeDriver {

    override fun currentSnapshot(): ExplorerScreenSnapshot {
        val service = serviceProvider()
        return service?.currentExplorerSnapshot(targetPackage)
            ?: ExplorerScreenSnapshot(packageName = null, nodes = emptyList())
    }

    private var graceUntilMs = android.os.SystemClock.elapsedRealtime() + RELAUNCH_GRACE_MS

    private fun beginGrace(ms: Long) {
        graceUntilMs = android.os.SystemClock.elapsedRealtime() + ms
    }

    override fun click(nodeId: Int): Boolean {
        val service = serviceProvider() ?: return false
        beginGrace(ACTION_GRACE_MS)
        return service.performExplorerClick(nodeId, targetPackage = targetPackage)
    }

    override fun pressBack(): Boolean {
        val service = serviceProvider() ?: return false
        beginGrace(ACTION_GRACE_MS)
        return service.performGlobalBack()
    }

    override fun settle() {
        if (settleMs <= 0L) return
        try {
            Thread.sleep(settleMs)
        } catch (e: InterruptedException) {
            VoxDebugLog.w("AccessibilityExplorerDriver", "settle interrupted: ${e.stackTraceToString()}")
            Thread.currentThread().interrupt()
        }
    }

    override fun openApp(packageName: String): Boolean {
        if (!packageName.equals(targetPackage, ignoreCase = true)) return false
        beginGrace(RELAUNCH_GRACE_MS)
        VoxActionMarker.markVoxAction(durationMs = RELAUNCH_GRACE_MS)
        return openAppFn(appContext, packageName)
    }

    override fun uiEventCount(): Long? = serviceProvider()?.explorerUiEventCount()

    override fun onWaiting() {
        val left = graceUntilMs - android.os.SystemClock.elapsedRealtime()
        if (left > 0L) VoxActionMarker.markVoxAction(durationMs = left.coerceAtMost(300L))
    }

    private companion object {
        const val RELAUNCH_GRACE_MS = 3_000L
        const val ACTION_GRACE_MS = 1_500L
    }
}
