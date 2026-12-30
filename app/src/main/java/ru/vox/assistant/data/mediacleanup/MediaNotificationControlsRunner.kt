package ru.vox.assistant.data.mediacleanup

import ru.vox.assistant.data.mediacleanup.profile.GenericMediaControlsStrategy
import ru.vox.assistant.data.mediacleanup.profile.HyperOsAppAliases
import ru.vox.assistant.data.mediacleanup.profile.MediaControlsOemStrategy
import ru.vox.core.debug.VoxDebugLog
import ru.vox.feature.a11y.ScreenDistiller.DistilledNode

/**
 * Shade media-widget pause/play/pause for a single package.
 * Clicks only [MediaNotificationControls.forPackageVerified] matches — never another app's
 * notification. Missing package match → [Outcome.UNSUPPORTED].
 */
class MediaNotificationControlsRunner(
    private val device: MediaCleanupDevice,
    private val strategy: MediaControlsOemStrategy = GenericMediaControlsStrategy(),
) {
    private var inControlCenter = false
    private var extraEvidence: List<String> = emptyList()

    enum class Outcome(val wire: String) {
        PASSED("passed"),
        UNSUPPORTED("unsupported"),
        FAILED("failed"),
        SKIPPED("skipped"),
    }

    data class Step(val id: String, val outcome: Outcome, val reason: String = "")

    data class Result(
        val outcome: Outcome,
        val reason: String,
        val steps: List<Step> = emptyList(),
    )

    private fun evidence(packageName: String): List<String> =
        (
            device.sessionsFor(packageName).mapNotNull { it.title } +
                listOfNotNull(device.appLabel(packageName)) +
                HyperOsAppAliases.forPackage(packageName) +
                extraEvidence
            )
            .map { it.trim() }
            .filter { it.length >= 2 }
            .distinct()

    private fun controlsFor(packageName: String): MediaNotificationControls.MediaControls {
        val nodes = if (inControlCenter) device.controlCenterNodes() else device.shadeNodes()
        return strategy.match(nodes, packageName, evidence(packageName))
    }

    /**
     * When listener access is off, report it as a possible cause while keeping the
     * unmatched code visible — access off is not a proven root cause (VLC can still pass).
     */
    private fun unmatchedReason(): String =
        if (!device.hasMediaSessionAccess()) {
            "notification_access_off;package_notification_unmatched"
        } else {
            "package_notification_unmatched"
        }

    /** Counts only — never logs titles, session names, or node text. */
    private fun logUnmatched(packageName: String) {
        val nodes = if (inControlCenter) device.controlCenterNodes() else device.shadeNodes()
        val hosts = nodes.mapNotNull { it.packageName }.distinct().size
        val toggles = nodes.count {
            MediaNotificationControls.isPause(it) || MediaNotificationControls.isPlay(it)
        }
        val evidenceCount = evidence(packageName).size
        val surface = if (inControlCenter) "control_center" else "shade"
        VoxDebugLog.w(
            TAG,
            "media unmatched pkg_len=${packageName.length} surface=$surface " +
                "hosts=$hosts toggles=$toggles evidence=$evidenceCount",
        )
    }

    private fun click(node: DistilledNode, packageName: String): Boolean =
        if (inControlCenter) device.clickControlCenterNode(node) else device.clickShadeNode(node, packageName)

    private fun dismiss(): Boolean =
        if (inControlCenter) device.back() else device.dismissNotificationShade() || device.back()

    /** Opens the Control Center and keeps it open only when the package's controls are there. */
    private fun openControlCenter(packageName: String, settleMs: Long): Boolean {
        for (open in listOf(device::openQuickSettings, device::openControlCenterGesture)) {
            if (!open()) continue
            device.settle(settleMs)
            inControlCenter = true
            if (controlsFor(packageName).present) return true
            val shown = device.controlCenterNodes().any {
                MediaNotificationControls.isPause(it) || MediaNotificationControls.isPlay(it)
            }
            device.back()
            device.settle(settleMs / 2)
            inControlCenter = false
            if (shown) return false
        }
        return false
    }

    /**
     * Opens the shade, requires a strict package match, then pause → play → pause.
     * Does not start in-app playback; the caller must already have media active.
     */
    fun run(packageName: String, settleMs: Long = 700L, titles: List<String> = emptyList()): Result {
        if (packageName.isBlank()) return Result(Outcome.SKIPPED, "no_package")
        inControlCenter = false
        extraEvidence = if (strategy.searchesControlCenter) titles else emptyList()
        try {
            return runSurfaces(packageName, settleMs)
        } finally {
            inControlCenter = false
            extraEvidence = emptyList()
        }
    }

    private fun runSurfaces(packageName: String, settleMs: Long): Result {
        val shadeOpen = device.openNotificationShade()
        if (!shadeOpen && !(strategy.searchesControlCenter && openControlCenter(packageName, settleMs))) {
            return Result(
                Outcome.UNSUPPORTED,
                "shade_unavailable",
                listOf(Step("shade", Outcome.UNSUPPORTED, "shade_unavailable")),
            )
        }
        if (shadeOpen) {
            device.settle(settleMs)
            if (strategy.searchesControlCenter && !controlsFor(packageName).present) {
                dismiss()
                device.settle(settleMs / 2)
                if (!openControlCenter(packageName, settleMs)) {
                    logUnmatched(packageName)
                    val reason = unmatchedReason()
                    return Result(
                        Outcome.UNSUPPORTED,
                        reason,
                        listOf(
                            Step("shade", Outcome.UNSUPPORTED, reason),
                            Step("dismiss", Outcome.PASSED),
                        ),
                    )
                }
            }
        }
        val steps = mutableListOf<Step>()
        var current = "shade"
        val result = try {
            runSteps(packageName, settleMs, steps) { current = it }
        } catch (t: Throwable) {
            dismiss()
            throw t
        }
        if (result.outcome != Outcome.PASSED) steps += Step(current, result.outcome, result.reason)
        val dismissed = dismiss()
        device.settle(settleMs / 2)
        steps += if (dismissed) Step("dismiss", Outcome.PASSED) else Step("dismiss", Outcome.FAILED, "shade_dismiss")
        return result.copy(steps = steps)
    }

    private fun runSteps(
        packageName: String,
        settleMs: Long,
        steps: MutableList<Step>,
        enter: (String) -> Unit,
    ): Result {
        fun pass(id: String, next: String) {
            steps += Step(id, Outcome.PASSED)
            enter(next)
        }
        var controls = controlsFor(packageName)
        if (!controls.present) {
            logUnmatched(packageName)
            return Result(Outcome.UNSUPPORTED, unmatchedReason())
        }
        pass("shade", "pause")

        fun sessionPlaying(): Boolean =
            device.sessionsFor(packageName).any { it.playing }

        val pause1 = controls.pause
            ?: return Result(Outcome.UNSUPPORTED, "no_shade_pause")
        if (!click(pause1, packageName)) {
            return Result(Outcome.FAILED, "shade_pause_click")
        }
        device.settle(settleMs)
        controls = controlsFor(packageName)
        if (controls.present.not()) {
            return Result(Outcome.UNSUPPORTED, "package_notification_unmatched")
        }
        val pausedOk = !sessionPlaying() || controls.play != null
        if (!pausedOk) return Result(Outcome.FAILED, "shade_not_paused")
        pass("pause", "play_notif")

        val play = controls.play
            ?: return Result(Outcome.UNSUPPORTED, "no_shade_play")
        if (!click(play, packageName)) {
            return Result(Outcome.FAILED, "shade_play_click")
        }
        device.settle(settleMs)
        controls = controlsFor(packageName)
        if (controls.present.not()) {
            return Result(Outcome.UNSUPPORTED, "package_notification_unmatched")
        }
        val playingOk = sessionPlaying() || controls.pause != null
        if (!playingOk) return Result(Outcome.FAILED, "shade_not_playing")
        pass("play_notif", "pause_again")

        val pause2 = controls.pause
            ?: return Result(Outcome.UNSUPPORTED, "no_shade_pause_2")
        if (!click(pause2, packageName)) {
            return Result(Outcome.FAILED, "shade_pause2_click")
        }
        device.settle(settleMs)
        controls = controlsFor(packageName)
        if (controls.present) {
            val paused2 = !sessionPlaying() || controls.play != null
            if (!paused2) return Result(Outcome.FAILED, "shade_not_paused_2")
        } else if (sessionPlaying()) {
            return Result(Outcome.FAILED, "shade_not_paused_2")
        }
        steps += Step("pause_again", Outcome.PASSED)
        return Result(Outcome.PASSED, "media_notification_ok")
    }

    /** True when the shade has a strict package-matched media notification. */
    fun hasPackageMediaNotification(packageName: String, settleMs: Long = 400L): Boolean {
        if (!device.openNotificationShade()) return false
        device.settle(settleMs)
        val present = MediaNotificationControls.forPackageVerified(device.shadeNodes(), packageName, evidence(packageName))
            .present
        device.dismissNotificationShade()
        device.settle(settleMs / 2)
        return present
    }

    private companion object {
        const val TAG = "MediaNotifControls"
    }
}
