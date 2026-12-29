package ru.vox.assistant.data.mediacleanup

import ru.vox.feature.a11y.RecentsNode
import ru.vox.feature.a11y.RecentsSnapshot
import ru.vox.feature.a11y.ScreenDistiller.DistilledNode

/**
 * Device ports for media cleanup and notification-control scenarios.
 * Fakes implement this in JVM unit tests.
 */
interface MediaCleanupDevice {
    fun hasMediaSessionAccess(): Boolean
    fun snapshot(): MediaCleanupSnapshot
    fun sessionsFor(packageName: String): List<MediaSessionInfo>
    fun isMusicActive(): Boolean
    fun pauseSession(session: MediaSessionInfo): Boolean
    fun playSession(session: MediaSessionInfo): Boolean
    fun nextSession(session: MediaSessionInfo): Boolean
    fun pauseViaA11y(packageName: String): Boolean
    fun packageWindows(packageName: String): List<MediaWindowInfo>
    fun windowNodes(packageName: String): List<DistilledNode>
    fun clickNode(node: DistilledNode, packageName: String): Boolean
    fun clickShadeNode(node: DistilledNode, packageName: String): Boolean = clickNode(node, packageName)
    fun dismissCloseControls(packageName: String): Boolean
    fun back(): Boolean
    fun home(): Boolean
    fun openRecents(): Boolean
    fun recentsSnapshot(): RecentsSnapshot
    fun performRecentsAction(node: RecentsNode, actionId: Int): Boolean
    fun clickRecentsNode(node: RecentsNode): Boolean
    fun swipeRecents(swipe: RecentsDismissPolicy.Swipe): Boolean
    /** Semantic scroll of the Recents container; never dismisses a card. */
    fun scrollRecents(container: RecentsNode, forward: Boolean): Boolean = false
    /** Launchable app labels keyed by package. */
    fun installedAppLabels(): Map<String, String> = emptyMap()
    fun startWindowTracking() = Unit
    /** Launchable packages that came to the foreground since [startWindowTracking]. */
    fun stopWindowTracking(): Set<String> = emptySet()
    fun appLabel(packageName: String): String?
    fun killBackgroundProcess(packageName: String): Boolean
    /** Null when the process state of another app cannot be observed. */
    fun isProcessRunning(packageName: String): Boolean? = null
    fun ownPackageName(): String
    fun foregroundPackage(): String?
    fun openNotificationShade(): Boolean
    fun dismissNotificationShade(): Boolean
    fun shadeNodes(): List<DistilledNode>
    /** Opens Control Center / quick settings. */
    fun openQuickSettings(): Boolean = false
    /** Opens Control Center with a swipe from the top-right edge. */
    fun openControlCenterGesture(): Boolean = false
    /** Nodes from SystemUI / miui.systemui.plugin Control Center windows. */
    fun controlCenterNodes(): List<DistilledNode> = emptyList()
    fun clickControlCenterNode(node: DistilledNode): Boolean = false
    fun isDeviceLocked(): Boolean
    fun settle(ms: Long)
}
