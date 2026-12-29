package ru.vox.assistant.data.explorer

import android.content.Context
import ru.vox.assistant.device.AppLauncher
import ru.vox.feature.a11y.VoxAccessibilityService
import ru.vox.feature.a11y.explorer.ExplorerScreenSnapshot
import ru.vox.feature.a11y.explorer.ExplorerTreeDriver

/**
 * Live [ExplorerTreeDriver] backed by [VoxAccessibilityService].
 * Clicks use the explorer-safe path (no blind status-bar gesture fallback).
 */
class AccessibilityExplorerDriver(
    private val appContext: Context,
    private val targetPackage: String,
    /** Engine owns settle waits; keep a tiny fallback for recovery hooks. */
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

    override fun click(nodeId: Int): Boolean {
        val service = serviceProvider() ?: return false
        return service.performExplorerClick(nodeId, targetPackage = targetPackage)
    }

    override fun pressBack(): Boolean {
        val service = serviceProvider() ?: return false
        return service.performGlobalBack()
    }

    override fun settle() {
        try {
            Thread.sleep(settleMs)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    override fun openApp(packageName: String): Boolean = openAppFn(appContext, packageName)
}
