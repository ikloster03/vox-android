package ru.vox.assistant.data.mediacleanup

/**
 * Pure decisions for post-run media cleanup. Never pauses pre-existing playback.
 * Global media keys are never allowed — only package sessions and in-app a11y.
 */
object MediaCleanupPolicy {

    const val NO_TARGETED_CONTROL = "no_targeted_control"

    fun sessionsStartedForPackage(
        before: MediaCleanupSnapshot,
        after: List<MediaSessionInfo>,
        packageName: String,
    ): List<MediaSessionInfo> {
        val pkg = packageName.lowercase()
        return after.filter { session ->
            session.id.packageName.equals(pkg, ignoreCase = true) &&
                session.id.key !in before.sessionKeys
        }
    }

    /**
     * Own playback only when the tested package gained a session during the run,
     * or the package UI still exposes a pause control. Music-active alone is never
     * enough (would imply an untargeted global pause).
     */
    fun hadOwnPlayback(
        ownSessions: List<MediaSessionInfo>,
        packageA11yPauseVisible: Boolean,
        packageShadeNotificationPresent: Boolean,
    ): Boolean =
        ownSessions.any { it.playing } ||
            ownSessions.isNotEmpty() ||
            packageA11yPauseVisible ||
            packageShadeNotificationPresent

    fun leftoverPip(windows: List<MediaWindowInfo>): Boolean =
        windows.any { it.isPip || it.isFloating }

    fun notificationOutcome(
        notificationPresent: Boolean?,
        playing: Boolean?,
    ): MediaNotificationOutcome = when {
        notificationPresent == null && playing == null -> MediaNotificationOutcome.NA
        notificationPresent == false -> MediaNotificationOutcome.GONE
        playing == true -> MediaNotificationOutcome.PLAYING
        playing == false -> MediaNotificationOutcome.PAUSED
        notificationPresent == true -> MediaNotificationOutcome.PAUSED
        else -> MediaNotificationOutcome.NA
    }

    fun buildReport(
        hadOwnPlayback: Boolean,
        paused: Boolean?,
        appClosed: Boolean?,
        pipLeft: Boolean?,
        notification: MediaNotificationOutcome,
        codes: List<String>,
        closedVia: String = RecentsDismissPolicy.CLOSED_VIA_NONE,
    ): MediaCleanupReport {
        val mediaPaused = when {
            !hadOwnPlayback -> MediaTriState.NA
            paused == true -> MediaTriState.YES
            paused == false -> MediaTriState.NO
            else -> MediaTriState.NA
        }
        val failed = (hadOwnPlayback && paused == false) ||
            pipLeft == true ||
            notification == MediaNotificationOutcome.PLAYING ||
            appClosed == false
        val via = closedVia.ifBlank { RecentsDismissPolicy.CLOSED_VIA_NONE }
        val detailCodes = codes.toMutableList()
        if (detailCodes.none { it.startsWith("closed_via=") }) {
            detailCodes += "closed_via=$via"
        }
        return MediaCleanupReport(
            mediaPaused = mediaPaused,
            appClosed = MediaTriState.from(appClosed),
            pipLeft = when (pipLeft) {
                true -> MediaTriState.YES
                false -> MediaTriState.NO
                null -> MediaTriState.NA
            },
            mediaNotification = notification,
            closedVia = via,
            detail = detailCodes.filter { it.isNotBlank() }.distinct().joinToString(",").ifBlank { "ok" },
            failed = failed,
        )
    }

    /** Heuristic: small application window that is not full-screen. */
    fun isFloatingWindow(
        isPip: Boolean,
        typeApplication: Boolean,
        width: Int,
        height: Int,
        screenW: Int,
        screenH: Int,
    ): Boolean {
        if (isPip) return true
        if (!typeApplication) return false
        if (screenW <= 0 || screenH <= 0) return false
        val area = width.toLong() * height.toLong()
        val screen = screenW.toLong() * screenH.toLong()
        if (screen <= 0L) return false
        return area > 0L && area * 2L < screen
    }

    fun youtubePackage(packageName: String): Boolean {
        val p = packageName.lowercase()
        return p == "com.google.android.youtube" ||
            p == "com.google.android.apps.youtube.music" ||
            p.startsWith("com.google.android.youtube.")
    }

    fun vlcPackage(packageName: String): Boolean {
        val p = packageName.lowercase()
        return p == "org.videolan.vlc" || p.startsWith("org.videolan.")
    }
}
