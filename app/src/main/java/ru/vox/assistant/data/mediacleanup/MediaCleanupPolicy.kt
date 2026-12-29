package ru.vox.assistant.data.mediacleanup

/**
 * Pure decisions for post-run media cleanup. Never pauses pre-existing playback.
 */
object MediaCleanupPolicy {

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
     * Global media-key pause is allowed only when we observed new package sessions
     * or music became active after a quiet before-snapshot for this package's run.
     */
    fun shouldSendMediaKey(
        before: MediaCleanupSnapshot,
        packageSessionsPlaying: Boolean,
        musicActiveNow: Boolean,
    ): Boolean {
        if (packageSessionsPlaying) return true
        if (!before.musicActive && musicActiveNow) return true
        return false
    }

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
        return MediaCleanupReport(
            mediaPaused = mediaPaused,
            appClosed = MediaTriState.from(appClosed),
            pipLeft = when (pipLeft) {
                true -> MediaTriState.YES
                false -> MediaTriState.NO
                null -> MediaTriState.NA
            },
            mediaNotification = notification,
            detail = codes.filter { it.isNotBlank() }.distinct().joinToString(",").ifBlank { "ok" },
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
        // Mini-players are typically well under half the screen.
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
