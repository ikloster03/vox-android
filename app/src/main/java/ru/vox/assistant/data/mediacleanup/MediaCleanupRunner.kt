package ru.vox.assistant.data.mediacleanup

import ru.vox.core.debug.VoxDebugLog

/**
 * Orchestrates before-snapshot + after-run cleanup for any package.
 * [quick]=true shortens retries (Overlay Stop path).
 *
 * Never sends global media keys. When the package posted a media notification
 * during the test, runs shade [MediaNotificationControlsRunner] unless
 * [runNotificationControls] is false (e.g. the scenario already was
 * `*.notification_controls`).
 */
class MediaCleanupRunner(
    private val device: MediaCleanupDevice,
) {
    fun snapshotBefore(): MediaCleanupSnapshot = device.snapshot()

    fun cleanup(
        packageName: String,
        before: MediaCleanupSnapshot,
        quick: Boolean = false,
        runNotificationControls: Boolean = true,
    ): MediaCleanupReport {
        if (packageName.isBlank()) return MediaCleanupReport.skipped("no_package")
        val codes = mutableListOf<String>()
        val retries = if (quick) 1 else 3
        val settleMs = if (quick) 250L else 700L
        val controlsRunner = MediaNotificationControlsRunner(device)

        val ownSessions = MediaCleanupPolicy.sessionsStartedForPackage(
            before,
            device.sessionsFor(packageName),
            packageName,
        )
        val a11yPause = device.windowNodes(packageName)
            .any { MediaNotificationControls.isPause(it) }

        var sawPackageShade = false
        if (runNotificationControls) {
            val likelyMedia = ownSessions.isNotEmpty() || a11yPause ||
                controlsRunner.hasPackageMediaNotification(packageName, settleMs / 2)
            if (likelyMedia) {
                val nc = controlsRunner.run(packageName, settleMs)
                codes += "notification_controls=${nc.outcome.wire}"
                if (nc.reason.isNotBlank()) codes += nc.reason
                if (nc.outcome == MediaNotificationControlsRunner.Outcome.FAILED) {
                    codes += "notification_controls_failed"
                }
                sawPackageShade = nc.outcome == MediaNotificationControlsRunner.Outcome.PASSED ||
                    nc.outcome == MediaNotificationControlsRunner.Outcome.FAILED
            }
        }

        val hadOwn = MediaCleanupPolicy.hadOwnPlayback(
            ownSessions = ownSessions,
            packageA11yPauseVisible = a11yPause,
            packageShadeNotificationPresent = sawPackageShade,
        )

        var paused: Boolean? = null
        if (hadOwn) {
            paused = pauseOwnPlayback(packageName, before, ownSessions, retries, settleMs, codes)
        } else {
            codes += "no_own_playback"
        }

        val close = closeApp(packageName, retries, settleMs, codes)
        dismissPipAndMiniplayers(packageName, retries, settleMs, codes)

        val windows = device.packageWindows(packageName)
        val pipLeft = if (windows.isEmpty()) {
            false
        } else {
            MediaCleanupPolicy.leftoverPip(windows)
        }
        if (pipLeft) codes += "pip_left"

        var notification = verifyNotification(packageName, before, settleMs, codes)
        if (notification == MediaNotificationOutcome.PLAYING && hadOwn) {
            pauseOwnPlayback(
                packageName,
                before,
                MediaCleanupPolicy.sessionsStartedForPackage(
                    before,
                    device.sessionsFor(packageName),
                    packageName,
                ),
                retries = 1,
                settleMs = settleMs,
                codes = codes,
            )
            notification = verifyNotification(packageName, before, settleMs, codes)
        }

        val stillPlaying = device.sessionsFor(packageName).any {
            it.id.key !in before.sessionKeys && it.playing
        } || notification == MediaNotificationOutcome.PLAYING

        if (hadOwn) {
            paused = !stillPlaying
        }

        val report = MediaCleanupPolicy.buildReport(
            hadOwnPlayback = hadOwn,
            paused = paused,
            appClosed = close.closed,
            pipLeft = pipLeft,
            notification = notification,
            codes = codes,
            closedVia = close.via,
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
        var usedTargeted = false
        repeat(retries.coerceAtLeast(1)) { attempt ->
            for (session in playing) {
                if (device.pauseSession(session)) {
                    codes += "session_pause"
                    usedTargeted = true
                }
            }
            if (device.pauseViaA11y(packageName)) {
                codes += "a11y_pause"
                usedTargeted = true
            }
            device.settle(settleMs)
            playing = MediaCleanupPolicy.sessionsStartedForPackage(
                before,
                device.sessionsFor(packageName),
                packageName,
            ).filter { it.playing }
            if (playing.isEmpty()) return true
            codes += "pause_retry_$attempt"
        }
        if (playing.isNotEmpty()) {
            codes += MediaCleanupPolicy.NO_TARGETED_CONTROL
        } else if (!usedTargeted) {
            codes += MediaCleanupPolicy.NO_TARGETED_CONTROL
        }
        return playing.isEmpty()
    }

    private data class CloseOutcome(val closed: Boolean, val via: String)

    /**
     * Real close: HOME → Recents dismiss → HOME → killBackgroundProcesses → verify.
     * Background alone is never treated as closed.
     */
    private fun closeApp(
        packageName: String,
        retries: Int,
        settleMs: Long,
        codes: MutableList<String>,
    ): CloseOutcome {
        if (RecentsDismissPolicy.isVoxPackage(packageName, device.ownPackageName())) {
            codes += RecentsDismissPolicy.REASON_VOX_SKIPPED
            device.home()
            device.settle(settleMs / 2)
            return CloseOutcome(closed = true, via = RecentsDismissPolicy.CLOSED_VIA_NONE)
        }

        val fg = device.foregroundPackage()
        if (fg != null && fg.equals(packageName, ignoreCase = true)) {
            codes += "was_foreground"
        } else {
            codes += "already_background"
        }

        device.home()
        device.settle(settleMs)

        var dismissed = false
        var via = RecentsDismissPolicy.CLOSED_VIA_NONE
        var attempts = 0
        while (attempts < retries.coerceAtLeast(1) && !dismissed) {
            if (!device.openRecents()) {
                codes += "recents_unavailable"
                break
            }
            device.settle(settleMs)
            val nodes = device.recentsNodes()
            val cards = RecentsDismissPolicy.cardNodes(nodes, packageName)
            if (cards.isEmpty()) {
                // Already gone from Recents — still kill + verify below.
                codes += "recents_card_absent"
                dismissed = true
                via = RecentsDismissPolicy.CLOSED_VIA_RECENTS
                device.home()
                device.settle(settleMs / 2)
                break
            }
            if (device.dismissRecentsCard(packageName, appLabel = null)) {
                codes += "recents_dismiss"
                dismissed = true
                via = RecentsDismissPolicy.CLOSED_VIA_RECENTS
                device.home()
                device.settle(settleMs)
                break
            }
            codes += "dismiss_retry_$attempts"
            attempts++
            device.home()
            device.settle(settleMs / 2)
        }

        if (!dismissed) {
            codes += RecentsDismissPolicy.REASON_DISMISS_FAILED
        }

        device.home()
        device.settle(settleMs / 2)
        if (device.killBackgroundProcess(packageName)) {
            codes += "kill_bg"
            if (via == RecentsDismissPolicy.CLOSED_VIA_NONE) {
                via = RecentsDismissPolicy.CLOSED_VIA_KILL
            }
        }

        // Verify: card must be absent in Recents.
        val verified = verifyRecentsGone(packageName, settleMs, codes)
        if (!verified) {
            codes += RecentsDismissPolicy.REASON_VERIFY_FAILED
            return CloseOutcome(closed = false, via = RecentsDismissPolicy.CLOSED_VIA_NONE)
        }
        codes += "app_closed"
        if (via == RecentsDismissPolicy.CLOSED_VIA_NONE) {
            via = RecentsDismissPolicy.CLOSED_VIA_KILL
        }
        return CloseOutcome(closed = true, via = via)
    }

    private fun verifyRecentsGone(
        packageName: String,
        settleMs: Long,
        codes: MutableList<String>,
    ): Boolean {
        if (!device.openRecents()) {
            // Cannot open Recents to verify — do not claim success.
            codes += RecentsDismissPolicy.REASON_CARD_NOT_FOUND
            device.home()
            return false
        }
        device.settle(settleMs)
        val present = RecentsDismissPolicy.cardStillPresent(device.recentsNodes(), packageName)
        device.home()
        device.settle(settleMs / 2)
        if (present) {
            codes += RecentsDismissPolicy.REASON_CARD_NOT_FOUND
            return false
        }
        return true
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
        before: MediaCleanupSnapshot,
        settleMs: Long,
        codes: MutableList<String>,
    ): MediaNotificationOutcome {
        val ownPlaying = MediaCleanupPolicy.sessionsStartedForPackage(
            before,
            device.sessionsFor(packageName),
            packageName,
        ).any { it.playing }
        if (!device.openNotificationShade()) {
            codes += "shade_unavailable"
            return MediaCleanupPolicy.notificationOutcome(
                notificationPresent = null,
                playing = if (device.hasMediaSessionAccess()) ownPlaying else null,
            )
        }
        device.settle(settleMs)
        val controls = MediaNotificationControls.forPackageStrict(
            device.shadeNodes(),
            packageName,
        )
        device.dismissNotificationShade()
        device.settle(settleMs / 2)
        val present = controls.present
        val outcome = MediaCleanupPolicy.notificationOutcome(
            notificationPresent = present,
            playing = when {
                !present -> false
                controls.pause != null -> true
                controls.play != null -> false
                else -> ownPlaying
            },
        )
        codes += "media_notification=${outcome.wire}"
        return outcome
    }

    companion object {
        private const val TAG = "MediaCleanup"
    }
}
