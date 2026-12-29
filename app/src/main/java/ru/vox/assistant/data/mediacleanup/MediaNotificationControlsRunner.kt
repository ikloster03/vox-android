package ru.vox.assistant.data.mediacleanup

/**
 * Shade media-widget pause/play/pause for a single package.
 * Clicks only [MediaNotificationControls.forPackageStrict] matches — never another app's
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

    data class Result(
        val outcome: Outcome,
        val reason: String,
    )

    /**
     * Opens the shade, requires a strict package match, then pause → play → pause.
     * Does not start in-app playback; the caller must already have media active.
     */
    fun run(packageName: String, settleMs: Long = 700L): Result {
        if (packageName.isBlank()) return Result(Outcome.SKIPPED, "no_package")
        if (!device.openNotificationShade()) {
            return Result(Outcome.UNSUPPORTED, "shade_unavailable")
        }
        device.settle(settleMs)
        try {
            var controls = MediaNotificationControls.forPackageStrict(
                device.shadeNodes(),
                packageName,
            )
            if (!controls.present) {
                return Result(Outcome.UNSUPPORTED, "package_notification_unmatched")
            }

            fun sessionPlaying(): Boolean =
                device.sessionsFor(packageName).any { it.playing }

            val pause1 = controls.pause
                ?: return Result(Outcome.UNSUPPORTED, "no_shade_pause")
            if (!device.clickNode(pause1, packageName)) {
                return Result(Outcome.FAILED, "shade_pause_click")
            }
            device.settle(settleMs)
            controls = MediaNotificationControls.forPackageStrict(device.shadeNodes(), packageName)
            if (controls.present.not()) {
                return Result(Outcome.UNSUPPORTED, "package_notification_unmatched")
            }
            val pausedOk = !sessionPlaying() || controls.play != null
            if (!pausedOk) return Result(Outcome.FAILED, "shade_not_paused")

            val play = controls.play
                ?: return Result(Outcome.UNSUPPORTED, "no_shade_play")
            if (!device.clickNode(play, packageName)) {
                return Result(Outcome.FAILED, "shade_play_click")
            }
            device.settle(settleMs)
            controls = MediaNotificationControls.forPackageStrict(device.shadeNodes(), packageName)
            if (controls.present.not()) {
                return Result(Outcome.UNSUPPORTED, "package_notification_unmatched")
            }
            val playingOk = sessionPlaying() || controls.pause != null
            if (!playingOk) return Result(Outcome.FAILED, "shade_not_playing")

            val pause2 = controls.pause
                ?: return Result(Outcome.UNSUPPORTED, "no_shade_pause_2")
            if (!device.clickNode(pause2, packageName)) {
                return Result(Outcome.FAILED, "shade_pause2_click")
            }
            device.settle(settleMs)
            controls = MediaNotificationControls.forPackageStrict(device.shadeNodes(), packageName)
            if (controls.present) {
                val paused2 = !sessionPlaying() || controls.play != null
                if (!paused2) return Result(Outcome.FAILED, "shade_not_paused_2")
            }
            return Result(Outcome.PASSED, "media_notification_ok")
        } finally {
            device.dismissNotificationShade()
            device.settle(settleMs / 2)
        }
    }

    /** True when the shade has a strict package-matched media notification. */
    fun hasPackageMediaNotification(packageName: String, settleMs: Long = 400L): Boolean {
        if (!device.openNotificationShade()) return false
        device.settle(settleMs)
        val present = MediaNotificationControls.forPackageStrict(
            device.shadeNodes(),
            packageName,
        ).present
        device.dismissNotificationShade()
        device.settle(settleMs / 2)
        return present
    }
}
