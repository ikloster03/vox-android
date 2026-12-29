package ru.vox.assistant.data.mediacleanup

import ru.vox.core.debug.VoxDebugLog

/**
 * Orchestrates before-snapshot + after-run cleanup for any package.
 * [quick]=true shortens retries (Overlay Stop path).
 */
class MediaCleanupRunner(
    private val device: MediaCleanupDevice,
) {
    fun snapshotBefore(): MediaCleanupSnapshot = device.snapshot()

    fun cleanup(
        packageName: String,
        before: MediaCleanupSnapshot,
        quick: Boolean = false,
    ): MediaCleanupReport {
        if (packageName.isBlank()) return MediaCleanupReport.skipped("no_package")
        val codes = mutableListOf<String>()
        val retries = if (quick) 1 else 3
        val settleMs = if (quick) 250L else 700L

        val ownSessions = MediaCleanupPolicy.sessionsStartedForPackage(
            before,
            device.sessionsFor(packageName),
            packageName,
        )
        val hadOwnPlayback = ownSessions.any { it.playing } ||
            MediaCleanupPolicy.shouldSendMediaKey(
                before,
                packageSessionsPlaying = ownSessions.any { it.playing },
                musicActiveNow = device.isMusicActive(),
            ) && !before.musicActive

        var paused: Boolean? = null
        if (hadOwnPlayback || ownSessions.isNotEmpty()) {
            paused = pauseOwnPlayback(packageName, before, ownSessions, retries, settleMs, codes)
        } else {
            codes += "no_own_playback"
        }

        val closed = closeApp(packageName, retries, settleMs, codes)
        dismissPipAndMiniplayers(packageName, retries, settleMs, codes)

        val windows = device.packageWindows(packageName)
        val pipLeft = if (windows.isEmpty()) {
            false
        } else {
            MediaCleanupPolicy.leftoverPip(windows)
        }
        if (pipLeft) codes += "pip_left"

        val notification = verifyNotification(packageName, settleMs, codes)
        if (notification == MediaNotificationOutcome.PLAYING) {
            // Last attempt to pause leftovers that re-surfaced after HOME.
            pauseOwnPlayback(packageName, before, device.sessionsFor(packageName).let {
                MediaCleanupPolicy.sessionsStartedForPackage(before, it, packageName)
            }, retries = 1, settleMs = settleMs, codes = codes)
        }

        val finalNotification = verifyNotification(packageName, settleMs, codes)
        val stillPlaying = device.sessionsFor(packageName).any {
            it.id.key !in before.sessionKeys && it.playing
        } || finalNotification == MediaNotificationOutcome.PLAYING

        if (hadOwnPlayback || ownSessions.isNotEmpty()) {
            paused = !stillPlaying
        }

        val report = MediaCleanupPolicy.buildReport(
            hadOwnPlayback = hadOwnPlayback || ownSessions.isNotEmpty(),
            paused = paused,
            appClosed = closed,
            pipLeft = pipLeft,
            notification = finalNotification,
            codes = codes,
        )
        VoxDebugLog.i(
            TAG,
            "cleanup pkg=$packageName failed=${report.failed} detail=${report.detail} " +
                "paused=${report.mediaPaused.wire} closed=${report.appClosed.wire} " +
                "pip=${report.pipLeft.wire} notif=${report.mediaNotification.wire}",
        )
        return report
    }

    private fun pauseOwnPlayback(
        packageName: String,
        before: MediaCleanupSnapshot,
        ownSessions: List<MediaSessionInfo>,
        retries: Int,
        settleMs: Long,
        codes: MutableList<String>,
    ): Boolean {
        var playing = ownSessions.filter { it.playing }
        repeat(retries) { attempt ->
            for (session in playing) {
                if (device.pauseSession(session)) codes += "session_pause"
            }
            val still = MediaCleanupPolicy.sessionsStartedForPackage(
                before,
                device.sessionsFor(packageName),
                packageName,
            ).filter { it.playing }
            if (still.isEmpty()) {
                if (!device.isMusicActive() || before.musicActive) return true
            }
            val allowKey = MediaCleanupPolicy.shouldSendMediaKey(
                before,
                packageSessionsPlaying = still.isNotEmpty(),
                musicActiveNow = device.isMusicActive(),
            )
            if (allowKey && device.pauseViaMediaKey()) codes += "media_key_pause"
            if (device.pauseViaA11y(packageName)) codes += "a11y_pause"
            device.settle(settleMs)
            playing = MediaCleanupPolicy.sessionsStartedForPackage(
                before,
                device.sessionsFor(packageName),
                packageName,
            ).filter { it.playing }
            if (playing.isEmpty() && (!device.isMusicActive() || before.musicActive)) {
                return true
            }
            codes += "pause_retry_$attempt"
        }
        val leftover = MediaCleanupPolicy.sessionsStartedForPackage(
            before,
            device.sessionsFor(packageName),
            packageName,
        ).any { it.playing }
        return !leftover && (!device.isMusicActive() || before.musicActive)
    }

    private fun closeApp(
        packageName: String,
        retries: Int,
        settleMs: Long,
        codes: MutableList<String>,
    ): Boolean {
        repeat(retries.coerceAtLeast(1)) {
            val fg = device.foregroundPackage()
            if (fg == null || !fg.equals(packageName, ignoreCase = true)) {
                codes += "already_background"
                device.home()
                device.settle(settleMs)
                return true
            }
            device.back()
            device.settle(settleMs)
        }
        device.home()
        device.settle(settleMs)
        val fg = device.foregroundPackage()
        val closed = fg == null || !fg.equals(packageName, ignoreCase = true)
        codes += if (closed) "app_closed" else "app_still_foreground"
        return closed
    }

    private fun dismissPipAndMiniplayers(
        packageName: String,
        retries: Int,
        settleMs: Long,
        codes: MutableList<String>,
    ) {
        repeat(retries.coerceAtLeast(1)) {
            val windows = device.packageWindows(packageName)
            if (!MediaCleanupPolicy.leftoverPip(windows)) return
            if (device.dismissCloseControls(packageName)) codes += "close_control"
            val nodes = device.windowNodes(packageName)
            if (MediaCleanupPolicy.youtubePackage(packageName)) {
                MediaNotificationControls.youtubeMiniplayerClose(nodes)?.let { node ->
                    if (device.clickNode(node, packageName)) codes += "youtube_miniplayer_close"
                }
            }
            if (MediaCleanupPolicy.vlcPackage(packageName)) {
                MediaNotificationControls.vlcPlayerClose(nodes)?.let { node ->
                    if (device.clickNode(node, packageName)) codes += "vlc_player_close"
                }
            }
            nodes.firstOrNull { MediaNotificationControls.isCloseControl(it) }?.let { node ->
                if (device.clickNode(node, packageName)) codes += "generic_close"
            }
            device.back()
            device.settle(settleMs)
        }
    }

    private fun verifyNotification(
        packageName: String,
        settleMs: Long,
        codes: MutableList<String>,
    ): MediaNotificationOutcome {
        val sessions = device.sessionsFor(packageName)
        val playing = sessions.any { it.playing }
        if (!device.openNotificationShade()) {
            codes += "shade_unavailable"
            return MediaCleanupPolicy.notificationOutcome(
                notificationPresent = null,
                playing = if (sessions.isEmpty() && !device.hasMediaSessionAccess()) null else playing,
            )
        }
        device.settle(settleMs)
        val controls = MediaNotificationControls.forPackageStrict(device.shadeNodes(), packageName)
            .let { strict ->
                if (strict.present) strict
                else MediaNotificationControls.forPackage(device.shadeNodes(), packageName)
            }
        device.dismissNotificationShade()
        device.settle(settleMs / 2)
        val present = controls.present
        val outcome = MediaCleanupPolicy.notificationOutcome(
            notificationPresent = present,
            playing = when {
                controls.pause != null -> true
                controls.play != null && controls.pause == null -> false
                else -> playing
            },
        )
        codes += "media_notification=${outcome.wire}"
        return outcome
    }

    companion object {
        private const val TAG = "MediaCleanup"
    }
}
