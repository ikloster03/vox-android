package ru.vox.assistant.data.explorer

import ru.vox.feature.a11y.VoxAccessibilityService
import ru.vox.feature.a11y.explorer.ExplorerScreenSnapshot
import ru.vox.feature.a11y.explorer.ExplorerTreeDriver

/**
 * Live [ExplorerTreeDriver] backed by [VoxAccessibilityService].
 */
class AccessibilityExplorerDriver(
    private val settleMs: Long = 450L,
    private val serviceProvider: () -> VoxAccessibilityService? = {
        VoxAccessibilityService.instance
    },
) : ExplorerTreeDriver {

    override fun currentSnapshot(): ExplorerScreenSnapshot {
        val service = serviceProvider()
        return service?.currentExplorerSnapshot()
            ?: ExplorerScreenSnapshot(packageName = null, nodes = emptyList())
    }

    override fun click(nodeId: Int): Boolean {
        val service = serviceProvider() ?: return false
        return service.performSemanticClick(nodeId)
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
}
