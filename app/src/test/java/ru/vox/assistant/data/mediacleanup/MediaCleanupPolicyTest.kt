package ru.vox.assistant.data.mediacleanup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaCleanupPolicyTest {

    @Test
    fun sessionsStartedForPackage_ignoresPreexisting() {
        val before = MediaCleanupSnapshot(
            sessionKeys = setOf("com.spotify.music|old"),
            musicActive = true,
        )
        val after = listOf(
            MediaSessionInfo(MediaSessionId("com.spotify.music", "old"), playing = true),
            MediaSessionInfo(MediaSessionId("org.videolan.vlc", "new"), playing = true),
        )
        val started = MediaCleanupPolicy.sessionsStartedForPackage(before, after, "org.videolan.vlc")
        assertEquals(1, started.size)
        assertEquals("org.videolan.vlc|new", started.single().id.key)
        assertTrue(
            MediaCleanupPolicy.sessionsStartedForPackage(before, after, "com.spotify.music").isEmpty(),
        )
    }

    @Test
    fun hadOwnPlayback_requiresPackageEvidence_notMusicAlone() {
        assertFalse(
            MediaCleanupPolicy.hadOwnPlayback(
                ownSessions = emptyList(),
                packageA11yPauseVisible = false,
                packageShadeNotificationPresent = false,
            ),
        )
        assertTrue(
            MediaCleanupPolicy.hadOwnPlayback(
                ownSessions = listOf(
                    MediaSessionInfo(MediaSessionId("org.videolan.vlc", "1"), playing = true),
                ),
                packageA11yPauseVisible = false,
                packageShadeNotificationPresent = false,
            ),
        )
        assertTrue(
            MediaCleanupPolicy.hadOwnPlayback(
                ownSessions = emptyList(),
                packageA11yPauseVisible = true,
                packageShadeNotificationPresent = false,
            ),
        )
    }

    @Test
    fun floatingHeuristic_andPackages() {
        assertTrue(
            MediaCleanupPolicy.isFloatingWindow(
                isPip = true,
                typeApplication = true,
                width = 400,
                height = 300,
                screenW = 1080,
                screenH = 2400,
            ),
        )
        assertTrue(
            MediaCleanupPolicy.isFloatingWindow(
                isPip = false,
                typeApplication = true,
                width = 400,
                height = 300,
                screenW = 1080,
                screenH = 2400,
            ),
        )
        assertFalse(
            MediaCleanupPolicy.isFloatingWindow(
                isPip = false,
                typeApplication = true,
                width = 1080,
                height = 2000,
                screenW = 1080,
                screenH = 2400,
            ),
        )
        assertTrue(MediaCleanupPolicy.youtubePackage("com.google.android.youtube"))
        assertTrue(MediaCleanupPolicy.vlcPackage("org.videolan.vlc"))
        assertFalse(MediaCleanupPolicy.youtubePackage("org.videolan.vlc"))
    }

    @Test
    fun buildReport_playingNotificationFails() {
        val report = MediaCleanupPolicy.buildReport(
            hadOwnPlayback = true,
            paused = true,
            appClosed = true,
            pipLeft = false,
            notification = MediaNotificationOutcome.PLAYING,
            codes = listOf("media_notification=playing"),
        )
        assertTrue(report.failed)
        assertEquals(MediaTriState.YES, report.mediaPaused)
        assertEquals(MediaNotificationOutcome.PLAYING, report.mediaNotification)
    }

    @Test
    fun buildReport_noOwnPlaybackIsNa() {
        val report = MediaCleanupPolicy.buildReport(
            hadOwnPlayback = false,
            paused = null,
            appClosed = true,
            pipLeft = false,
            notification = MediaNotificationOutcome.GONE,
            codes = listOf("no_own_playback"),
        )
        assertFalse(report.failed)
        assertEquals(MediaTriState.NA, report.mediaPaused)
    }

    @Test
    fun buildReport_noTargetedControlIsNo() {
        val report = MediaCleanupPolicy.buildReport(
            hadOwnPlayback = true,
            paused = false,
            appClosed = true,
            pipLeft = false,
            notification = MediaNotificationOutcome.NA,
            codes = listOf(MediaCleanupPolicy.NO_TARGETED_CONTROL),
        )
        assertTrue(report.failed)
        assertEquals(MediaTriState.NO, report.mediaPaused)
        assertTrue(report.detail.contains(MediaCleanupPolicy.NO_TARGETED_CONTROL))
    }
}
