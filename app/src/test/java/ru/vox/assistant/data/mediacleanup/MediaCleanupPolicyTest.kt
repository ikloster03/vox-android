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
    fun shouldSendMediaKey_onlyWhenOwnPlayback() {
        val quiet = MediaCleanupSnapshot(emptySet(), musicActive = false)
        val busy = MediaCleanupSnapshot(setOf("other|1"), musicActive = true)
        assertTrue(MediaCleanupPolicy.shouldSendMediaKey(quiet, packageSessionsPlaying = true, musicActiveNow = true))
        assertTrue(MediaCleanupPolicy.shouldSendMediaKey(quiet, packageSessionsPlaying = false, musicActiveNow = true))
        assertFalse(MediaCleanupPolicy.shouldSendMediaKey(busy, packageSessionsPlaying = false, musicActiveNow = true))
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
}
