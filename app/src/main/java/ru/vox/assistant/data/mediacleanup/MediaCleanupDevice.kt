package ru.vox.assistant.data.mediacleanup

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
    fun dismissCloseControls(packageName: String): Boolean
    fun back(): Boolean
    fun home(): Boolean
    fun openRecents(): Boolean
    fun recentsNodes(): List<DistilledNode>
    /** Dismiss a11y action / close control / swipe on the card for [packageName]. */
    fun dismissRecentsCard(packageName: String, appLabel: String?): Boolean
    fun killBackgroundProcess(packageName: String): Boolean
    fun ownPackageName(): String
    fun foregroundPackage(): String?
    fun openNotificationShade(): Boolean
    fun dismissNotificationShade(): Boolean
    fun shadeNodes(): List<DistilledNode>
    fun isDeviceLocked(): Boolean
    fun settle(ms: Long)
}
