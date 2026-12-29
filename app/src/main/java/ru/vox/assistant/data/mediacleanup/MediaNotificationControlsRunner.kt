package ru.vox.assistant.data.mediacleanup

/**
 * Shade media-widget pause/play/pause for a single package.
 * Clicks only [MediaNotificationControls.forPackageVerified] matches — never another app's
 * notification. Missing package match → [Outcome.UNSUPPORTED].
 */
class MediaNotificationControlsRunner(
    private val device: MediaCleanupDevice,
) {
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

    private fun controlsFor(packageName: String): MediaNotificationControls.MediaControls {
        val evidence = device.sessionsFor(packageName).mapNotNull { it.title } +
            listOfNotNull(device.appLabel(packageName))
        return MediaNotificationControls.forPackageVerified(device.shadeNodes(), packageName, evidence)
    }

    /**
     * Opens the shade, requires a strict package match, then pause → play → pause.
     * Does not start in-app playback; the caller must already have media active.
     */
    fun run(packageName: String, settleMs: Long = 700L): Result {
        if (packageName.isBlank()) return Result(Outcome.SKIPPED, "no_package")
        if (!device.openNotificationShade()) {
            return Result(
                Outcome.UNSUPPORTED,
                "shade_unavailable",
                listOf(Step("shade", Outcome.UNSUPPORTED, "shade_unavailable")),
            )
        }
        device.settle(settleMs)
        val steps = mutableListOf<Step>()
        var current = "shade"
        val result = try {
            runSteps(packageName, settleMs, steps) { current = it }
        } catch (t: Throwable) {
            device.dismissNotificationShade()
            throw t
        }
        if (result.outcome != Outcome.PASSED) steps += Step(current, result.outcome, result.reason)
        val dismissed = device.dismissNotificationShade() || device.back()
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
            return Result(Outcome.UNSUPPORTED, "package_notification_unmatched")
        }
        pass("shade", "pause")

        fun sessionPlaying(): Boolean =
            device.sessionsFor(packageName).any { it.playing }

        val pause1 = controls.pause
            ?: return Result(Outcome.UNSUPPORTED, "no_shade_pause")
        if (!device.clickShadeNode(pause1, packageName)) {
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
        if (!device.clickShadeNode(play, packageName)) {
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
        if (!device.clickShadeNode(pause2, packageName)) {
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
        val present = controlsFor(packageName).present
        device.dismissNotificationShade()
        device.settle(settleMs / 2)
        return present
    }
}
