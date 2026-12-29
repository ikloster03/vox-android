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
    fun pauseViaMediaKey(): Boolean
    fun pauseViaA11y(packageName: String): Boolean
    fun packageWindows(packageName: String): List<MediaWindowInfo>
    fun windowNodes(packageName: String): List<DistilledNode>
    fun clickNode(node: DistilledNode, packageName: String): Boolean
    fun dismissCloseControls(packageName: String): Boolean
    fun back(): Boolean
    fun home(): Boolean
    fun foregroundPackage(): String?
    fun openNotificationShade(): Boolean
    fun dismissNotificationShade(): Boolean
    fun shadeNodes(): List<DistilledNode>
    fun isDeviceLocked(): Boolean
    fun settle(ms: Long)
}
