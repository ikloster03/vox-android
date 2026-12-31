package ru.vox.assistant.data.mediacleanup

import ru.vox.assistant.data.mediacleanup.profile.GenericMediaControlsStrategy
import ru.vox.assistant.data.mediacleanup.profile.GenericRecentsStrategy
import ru.vox.assistant.data.mediacleanup.profile.MediaControlsOemStrategy
import ru.vox.assistant.data.mediacleanup.profile.MediaControlsStrategyFactory
import ru.vox.assistant.data.mediacleanup.profile.RecentsOemStrategy
import ru.vox.assistant.data.mediacleanup.profile.RecentsStrategyFactory
import ru.vox.assistant.data.scenarios.profile.DeviceProfileDetector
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
    recentsStrategy: RecentsOemStrategy = GenericRecentsStrategy(),
    mediaControlsStrategy: MediaControlsOemStrategy = GenericMediaControlsStrategy(),
) {
    private val appCloser = AppCloser(device, recentsStrategy)
    private val controlsRunner = MediaNotificationControlsRunner(device, mediaControlsStrategy)

    fun startWindowTracking() = device.startWindowTracking()

    fun stopWindowTracking(): Set<String> = device.stopWindowTracking()

    /** Dismisses leftover Recents cards of [packages]; null when Recents is unavailable. */
    fun sweep(packages: Map<String, String?>): List<String>? = appCloser.sweep(packages)

    fun snapshotBefore(): MediaCleanupSnapshot = device.snapshot()

    fun cleanup(
        packageName: String,
        before: MediaCleanupSnapshot,
        quick: Boolean = false,
        runNotificationControls: Boolean = true,
        closeApp: Boolean = true,
        appLabel: String? = null,
        /** Clock packs: never treat timer/alarm notifications as media or pause them. */
        skipMediaPause: Boolean = false,
    ): MediaCleanupReport {
        if (packageName.isBlank()) return MediaCleanupReport.skipped("no_package")
        val codes = mutableListOf<String>()
        val retries = if (quick) 1 else 3
        val settleMs = if (quick) 250L else 700L
        if (skipMediaPause) {
            codes += "clock_skip_media"
            val close = if (closeApp) {
                appCloser.close(packageName, appLabel, if (quick) 350L else settleMs).also {
                    codes.addAll(0, it.codes)
                }
            } else {
                device.home()
                device.settle(settleMs / 2)
                AppCloser.Outcome(null, RecentsDismissPolicy.CLOSED_VIA_NONE, emptyList())
            }
            return MediaCleanupPolicy.buildReport(
                hadOwnPlayback = false,
                paused = null,
                appClosed = close.closed,
                pipLeft = null,
                notification = MediaNotificationOutcome.NA,
                codes = codes,
                closedVia = close.via,
            )
        }
        var ownSessions = MediaCleanupPolicy.sessionsStartedForPackage(
            before,
            device.sessionsFor(packageName),
            packageName,
        )
        var a11yPause = device.windowNodes(packageName)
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

        var hadOwn = MediaCleanupPolicy.hadOwnPlayback(
            ownSessions = ownSessions,
            packageA11yPauseVisible = a11yPause,
            packageShadeNotificationPresent = sawPackageShade,
        )

        // Late start: playback may appear after the scenario already timed out.
        // Bounded re-check for package-bound pause / new session only — never foreign apps.
        if (!hadOwn && !quick && !skipMediaPause) {
            val lateRetries = if (retries <= 1) 1 else 2
            for (attempt in 0 until lateRetries) {
                device.settle(settleMs)
                ownSessions = MediaCleanupPolicy.sessionsStartedForPackage(
                    before,
                    device.sessionsFor(packageName),
                    packageName,
                )
                a11yPause = device.windowNodes(packageName)
                    .any { MediaNotificationControls.isPause(it) }
                if (!sawPackageShade && runNotificationControls) {
                    sawPackageShade = controlsRunner.hasPackageMediaNotification(
                        packageName,
                        settleMs / 2,
                    )
                }
                hadOwn = MediaCleanupPolicy.hadOwnPlayback(
                    ownSessions = ownSessions,
                    packageA11yPauseVisible = a11yPause,
                    packageShadeNotificationPresent = sawPackageShade,
                )
                if (hadOwn) {
                    codes += "late_own_playback_$attempt"
                    break
                }
            }
        }

        var paused: Boolean? = null
        if (hadOwn) {
            paused = pauseOwnPlayback(packageName, before, ownSessions, retries, settleMs, codes)
        } else {
            codes += "no_own_playback"
        }

        val close = if (closeApp) {
            appCloser.close(packageName, appLabel, if (quick) 350L else settleMs).also {
                codes.addAll(0, it.codes)
            }
        } else {
            device.home()
            device.settle(settleMs / 2)
            AppCloser.Outcome(null, RecentsDismissPolicy.CLOSED_VIA_NONE, emptyList())
        }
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
            paused = pauseOwnPlayback(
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
            paused = paused == true && !stillPlaying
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
            // Without session access the UI may be the only evidence of playback.
            val pauseVisible = device.windowNodes(packageName).any { MediaNotificationControls.isPause(it) }
            if (playing.isEmpty() && !pauseVisible) return true
            codes += "pause_retry_$attempt"
        }
        codes += if (usedTargeted) "pause_unverified" else MediaCleanupPolicy.NO_TARGETED_CONTROL
        return false
    }

    /** Closes [packageName] once its group of scenarios and artifact cleanup are done. */
    fun closeApp(packageName: String, appLabel: String? = null, quick: Boolean = false): MediaCleanupReport {
        if (packageName.isBlank()) return MediaCleanupReport.skipped("no_package")
        val close = appCloser.close(packageName, appLabel, if (quick) 350L else 700L)
        val report = MediaCleanupPolicy.buildReport(
            hadOwnPlayback = false,
            paused = null,
            appClosed = close.closed,
            pipLeft = null,
            notification = MediaNotificationOutcome.NA,
            codes = close.codes,
            closedVia = close.via,
        )
        VoxDebugLog.i(TAG, "close pkg=$packageName closed=${report.appClosed.wire} detail=${report.detail}")
        return report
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
        val controls = MediaNotificationControls.forPackageVerified(
            device.shadeNodes(),
            packageName,
            device.sessionsFor(packageName).mapNotNull { it.title } +
                listOfNotNull(device.appLabel(packageName)),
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

        /** Runner using the OEM strategies of the current device profile. */
        fun forDevice(context: android.content.Context): MediaCleanupRunner {
            val profile = DeviceProfileDetector.current(context)
            return MediaCleanupRunner(
                AndroidMediaCleanupDevice(context),
                RecentsStrategyFactory.create(profile),
                MediaControlsStrategyFactory.create(profile),
            )
        }
    }
}
