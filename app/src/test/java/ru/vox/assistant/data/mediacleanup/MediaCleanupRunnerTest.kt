package ru.vox.assistant.data.mediacleanup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.feature.a11y.ScreenDistiller.DistilledNode

class MediaCleanupRunnerTest {

    @Test
    fun cleanup_pausesOwnSession_closesApp_andClearsPip() {
        val device = FakeMediaCleanupDevice(MediaShadeFixtures.VLC).apply {
            foreground = MediaShadeFixtures.VLC
            addPlayingSession(MediaShadeFixtures.VLC)
            windows += MediaWindowInfo(MediaShadeFixtures.VLC, isPip = true, isFloating = true)
            appNodes = MediaShadeFixtures.vlcPipPlayer()
            shade = MediaShadeFixtures.vlcShade(playing = true)
        }
        val before = device.snapshot().let {
            // Pretend session appeared after before-snapshot.
            MediaCleanupSnapshot(emptySet(), musicActive = false)
        }
        val report = MediaCleanupRunner(device).cleanup(MediaShadeFixtures.VLC, before)
        assertFalse(report.failed)
        assertEquals(MediaTriState.YES, report.mediaPaused)
        assertEquals(MediaTriState.YES, report.appClosed)
        assertEquals(MediaTriState.NO, report.pipLeft)
        assertTrue(device.homes >= 1)
        assertTrue(device.sessions.none { it.playing })
    }

    @Test
    fun firstLateSessionIsPausedEvenWhenTheNextReadIsEmpty() {
        val fake = FakeMediaCleanupDevice(MediaShadeFixtures.VLC)
        val session = MediaSessionInfo(MediaSessionId(fake.packageName, "late"), playing = true)
        val device = object : MediaCleanupDevice by fake {
            private var reads = 0
            override fun sessionsFor(packageName: String): List<MediaSessionInfo> =
                if (++reads == 2) listOf(session) else emptyList()
        }
        MediaCleanupRunner(device).cleanup(
            fake.packageName, MediaCleanupSnapshot.EMPTY, runNotificationControls = false, closeApp = false,
        )
        assertEquals(listOf(session.id.key), fake.pausedSessions)
    }

    @Test
    fun visiblePauseAfterFailedClick_isNotConfirmedWithoutSessionAccess() {
        val fake = FakeMediaCleanupDevice(MediaShadeFixtures.VLC).apply {
            sessionAccess = false
            appNodes = MediaShadeFixtures.vlcPipPlayer()
        }
        val device = object : MediaCleanupDevice by fake {
            override fun pauseViaA11y(packageName: String) = false
        }
        val report = MediaCleanupRunner(device).cleanup(
            fake.packageName, MediaCleanupSnapshot.EMPTY, runNotificationControls = false, closeApp = false,
        )
        assertEquals(MediaTriState.NO, report.mediaPaused)
        assertTrue(report.failed)
    }

    @Test
    fun cleanup_doesNotTouchPreexistingMusic() {
        val device = FakeMediaCleanupDevice("com.android.chrome").apply {
            foreground = "com.android.chrome"
            addPlayingSession("com.spotify.music", tag = "pre")
            musicActive = true
        }
        val before = device.snapshot()
        val report = MediaCleanupRunner(device).cleanup("com.android.chrome", before)
        assertFalse(report.failed)
        assertEquals(MediaTriState.NA, report.mediaPaused)
        assertTrue(device.sessions.any { it.playing && it.id.packageName == "com.spotify.music" })
    }

    @Test
    fun cleanup_clockSkipMedia_doesNotPauseOrPressControls() {
        val pkg = "com.android.deskclock"
        val device = FakeMediaCleanupDevice(pkg).apply {
            foreground = pkg
            addPlayingSession(pkg, tag = "timer")
            musicActive = true
            shade = listOf(
                DistilledNode(
                    1, text = "Пауза", clickable = true, packageName = pkg,
                    left = 0, top = 100, right = 200, bottom = 200,
                ),
            )
            a11yPauses = 0
        }
        val before = MediaCleanupSnapshot(emptySet(), musicActive = false)
        val report = MediaCleanupRunner(device).cleanup(
            pkg, before, closeApp = false, skipMediaPause = true,
        )
        assertFalse(report.failed)
        assertEquals(MediaTriState.NA, report.mediaPaused)
        assertEquals(0, device.a11yPauses)
        assertTrue(device.pausedSessions.isEmpty())
        assertTrue(report.detail.contains("clock_skip_media"))
        assertTrue(device.sessions.any { it.playing })
    }

    @Test
    fun cleanup_neverUsesGlobalMediaKeys_reportsNoTargetedControl() {
        val pkg = "com.example.player"
        val device = FakeMediaCleanupDevice(pkg).apply {
            foreground = pkg
            // Own session exists but pauseSession will fail (empty controllers after clear).
            addPlayingSession(pkg)
        }
        val before = MediaCleanupSnapshot.EMPTY
        val runner = MediaCleanupRunner(object : MediaCleanupDevice by device {
            override fun pauseSession(session: MediaSessionInfo): Boolean = false
            override fun pauseViaA11y(packageName: String): Boolean = false
            override fun sessionsFor(packageName: String): List<MediaSessionInfo> =
                device.sessionsFor(packageName).map { it.copy(playing = true) }
            override fun shadeNodes(): List<DistilledNode> = emptyList()
            override fun openNotificationShade(): Boolean = true
        })
        val report = runner.cleanup(pkg, before, runNotificationControls = false)
        assertEquals(MediaTriState.NO, report.mediaPaused)
        assertTrue(report.detail.contains(MediaCleanupPolicy.NO_TARGETED_CONTROL))
        assertTrue(report.failed)
    }

    @Test
    fun cleanup_runsNotificationControlsForNonMediaPackageWithShade() {
        val pkg = "com.android.chrome"
        val device = FakeMediaCleanupDevice(pkg).apply {
            foreground = pkg
            addPlayingSession(pkg)
            shade = listOf(
                MediaShadeFixtures.node(1, pkg, text = "Video"),
                MediaShadeFixtures.node(2, pkg, desc = "Pause", viewId = "pause"),
                MediaShadeFixtures.node(3, pkg, desc = "Play", viewId = "play"),
            )
        }
        // Start with playing shade; clickNode toggles pause↔play.
        device.shade = listOf(
            MediaShadeFixtures.node(1, pkg, text = "Video"),
            MediaShadeFixtures.node(2, pkg, desc = "Pause", viewId = "btn_pause"),
        )
        val report = MediaCleanupRunner(device).cleanup(pkg, MediaCleanupSnapshot.EMPTY)
        assertTrue(
            "detail=${report.detail}",
            report.detail.contains("notification_controls=passed") ||
                report.detail.contains("notification_controls=failed") ||
                report.detail.contains("notification_controls=unsupported"),
        )
    }

    @Test
    fun cleanup_youtubeMiniplayerHelper() {
        val device = FakeMediaCleanupDevice(MediaShadeFixtures.YOUTUBE).apply {
            foreground = MediaShadeFixtures.YOUTUBE
            addPlayingSession(MediaShadeFixtures.YOUTUBE)
            windows += MediaWindowInfo(MediaShadeFixtures.YOUTUBE, isPip = false, isFloating = true)
            appNodes = MediaShadeFixtures.youtubeMiniplayer()
            shade = MediaShadeFixtures.youtubeShade(playing = false)
        }
        val before = MediaCleanupSnapshot.EMPTY
        val report = MediaCleanupRunner(device).cleanup(MediaShadeFixtures.YOUTUBE, before)
        assertTrue(report.detail.contains("youtube_miniplayer_close") || report.pipLeft == MediaTriState.NO)
        assertFalse(report.failed)
    }

    @Test
    fun cleanup_unknownAppVideo() {
        val pkg = MediaShadeFixtures.UNKNOWN_VIDEO
        val device = FakeMediaCleanupDevice(pkg).apply {
            foreground = pkg
            addPlayingSession(pkg)
            windows += MediaWindowInfo(pkg, isPip = true, isFloating = true)
            appNodes = listOf(
                MediaShadeFixtures.node(1, pkg, desc = "Close", clickable = true),
                MediaShadeFixtures.node(2, pkg, desc = "Pause", clickable = true),
            )
            shade = MediaShadeFixtures.unknownAppVideoShade(playing = false)
        }
        val report = MediaCleanupRunner(device).cleanup(pkg, MediaCleanupSnapshot.EMPTY)
        assertEquals(MediaTriState.YES, report.mediaPaused)
        assertEquals(MediaNotificationOutcome.PAUSED, report.mediaNotification)
        assertFalse(report.failed)
    }

    @Test
    fun cleanup_playingNotificationFails() {
        val pkg = MediaShadeFixtures.YA_MUSIC
        val device = FakeMediaCleanupDevice(pkg).apply {
            foreground = "com.android.launcher"
            addPlayingSession(pkg)
            shade = MediaShadeFixtures.yaMusicShade(playing = true)
        }
        // Stubborn playback: sessions stay playing and shade keeps a Pause control.
        val runner = MediaCleanupRunner(object : MediaCleanupDevice by device {
            override fun sessionsFor(packageName: String): List<MediaSessionInfo> =
                device.sessionsFor(packageName).map { it.copy(playing = true) }

            override fun isMusicActive(): Boolean = true

            override fun shadeNodes(): List<DistilledNode> =
                MediaShadeFixtures.yaMusicShade(playing = true)
        })
        val report = runner.cleanup(pkg, MediaCleanupSnapshot.EMPTY)
        assertTrue(report.failed)
        assertEquals(MediaNotificationOutcome.PLAYING, report.mediaNotification)
    }
}
