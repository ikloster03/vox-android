package ru.vox.assistant.data.mediacleanup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.assistant.data.mediacleanup.profile.HyperOsMediaControlsStrategy
import ru.vox.assistant.data.scenarios.profile.ScenarioStrategyTier

class MediaNotificationControlsRunnerTest {

    @Test
    fun unmatchedPackage_isUnsupported_andDoesNotClickOtherAppsButtons() {
        val target = "com.android.chrome"
        val device = FakeMediaCleanupDevice(target).apply {
            // Shade only has YouTube — must not click those controls for Chrome.
            shade = MediaShadeFixtures.youtubeShade(playing = true)
            addPlayingSession(target)
        }
        val result = MediaNotificationControlsRunner(device).run(target)
        assertEquals(
            MediaNotificationControlsRunner.Outcome.UNSUPPORTED,
            result.outcome,
        )
        assertEquals("package_notification_unmatched", result.reason)
        assertTrue(device.clicks.isEmpty())
    }

    @Test
    fun matchedPackage_pausePlayPause_passes() {
        val pkg = MediaShadeFixtures.YA_MUSIC
        val device = FakeMediaCleanupDevice(pkg).apply {
            addPlayingSession(pkg)
            shade = MediaShadeFixtures.yaMusicShade(playing = true)
        }
        val result = MediaNotificationControlsRunner(device).run(pkg)
        assertEquals(MediaNotificationControlsRunner.Outcome.PASSED, result.outcome)
        assertTrue(device.clicks.isNotEmpty())
        assertFalse(device.sessions.any { it.playing })
    }

    @Test
    fun systemUiWidget_withSessionTitle_passes() {
        val pkg = MediaShadeFixtures.VLC
        val device = FakeMediaCleanupDevice(pkg).apply {
            addPlayingSession(pkg, title = "movie.mkv")
            shade = listOf(
                MediaShadeFixtures.node(1, "com.android.systemui", text = "movie.mkv"),
                MediaShadeFixtures.node(2, "com.android.systemui", desc = "Pause"),
            )
        }
        val result = MediaNotificationControlsRunner(device).run(pkg)
        assertEquals(result.reason, MediaNotificationControlsRunner.Outcome.PASSED, result.outcome)
        assertEquals(listOf("shade", "pause", "play_notif", "pause_again", "dismiss"), result.steps.map { it.id })
    }

    @Test
    fun hyperOsControlCenter_pausePlayPause_passes() {
        val pkg = MediaShadeFixtures.YA_MUSIC
        val device = FakeMediaCleanupDevice(pkg).apply {
            addPlayingSession(pkg, title = "Track")
            controlCenter = ControlCenterFixtures.hyperOsMedia(playing = true, title = "Track")
            shade = emptyList()
        }
        val strategy = HyperOsMediaControlsStrategy(ScenarioStrategyTier.OEM_VERIFIED)
        val result = MediaNotificationControlsRunner(device, strategy).run(pkg)
        assertEquals(MediaNotificationControlsRunner.Outcome.PASSED, result.outcome)
        assertTrue(device.clicks.isNotEmpty())
        assertFalse(device.shadeOpen)
        assertFalse(device.quickSettingsOpen)
    }

    @Test
    fun hyperOsControlCenter_unattributedPlayerIsNeverPressed() {
        val pkg = MediaShadeFixtures.YOUTUBE
        val device = FakeMediaCleanupDevice(pkg).apply {
            addPlayingSession(pkg, title = "Моё видео")
            controlCenter = ControlCenterFixtures.hyperOsMedia(playing = true, title = "Чужой трек")
        }
        val strategy = HyperOsMediaControlsStrategy(ScenarioStrategyTier.OEM_VERIFIED)
        val result = MediaNotificationControlsRunner(device, strategy).run(pkg)
        assertEquals(MediaNotificationControlsRunner.Outcome.UNSUPPORTED, result.outcome)
        assertEquals("package_notification_unmatched", result.reason)
        assertTrue(device.clicks.isEmpty())
        assertFalse(device.quickSettingsOpen)
    }

    @Test
    fun hyperOsControlCenter_matchesInAppTitleWithoutSession() {
        val pkg = MediaShadeFixtures.AUDIOBOOK
        val device = FakeMediaCleanupDevice(pkg).apply {
            controlCenter = ControlCenterFixtures.hyperOsMedia(playing = true, title = "Глава третья")
        }
        val strategy = HyperOsMediaControlsStrategy(ScenarioStrategyTier.OEM_VERIFIED)
        val result = MediaNotificationControlsRunner(device, strategy).run(pkg, titles = listOf("Глава третья"))
        assertEquals(result.reason, MediaNotificationControlsRunner.Outcome.PASSED, result.outcome)
        assertEquals("shade", result.steps.first().id)
    }

    @Test
    fun hyperOsControlCenter_matchesAppAliasWithoutSessionTitle() {
        val pkg = MediaShadeFixtures.YOUTUBE
        val device = FakeMediaCleanupDevice(pkg).apply {
            // No MediaSession title — attribute via launcher/app alias shown in Control Center.
            controlCenter = ControlCenterFixtures.hyperOsMedia(playing = true, title = "YouTube")
        }
        val strategy = HyperOsMediaControlsStrategy(ScenarioStrategyTier.OEM_VERIFIED)
        val result = MediaNotificationControlsRunner(device, strategy).run(pkg)
        assertEquals(result.reason, MediaNotificationControlsRunner.Outcome.PASSED, result.outcome)
        assertTrue(device.clicks.isNotEmpty())
    }

    @Test
    fun hyperOsControlCenter_twoPlayers_onlyAttributedIsPressed() {
        val pkg = MediaShadeFixtures.YOUTUBE
        val foreign = MediaShadeFixtures.YA_MUSIC
        val host = "miui.systemui.plugin"
        fun n(id: Int, text: String? = null, desc: String? = null, viewId: String? = null, top: Int) =
            MediaShadeFixtures.node(id, host, text = text, desc = desc, viewId = viewId)
                .copy(top = top, bottom = top + 60)
        val device = FakeMediaCleanupDevice(pkg).apply {
            controlCenter = listOf(
                n(1, text = "Чужой трек", viewId = "media_title", top = 100),
                n(2, desc = "Пауза", viewId = "action2", top = 120),
                n(3, text = "YouTube", viewId = "media_title2", top = 900),
                n(4, desc = "Пауза", viewId = "action2b", top = 920),
            )
            addPlayingSession(foreign, title = "Чужой трек")
            addPlayingSession(pkg, title = "Моё видео")
        }
        val strategy = HyperOsMediaControlsStrategy(ScenarioStrategyTier.OEM_VERIFIED)
        val result = MediaNotificationControlsRunner(device, strategy).run(pkg)
        assertEquals(result.reason, MediaNotificationControlsRunner.Outcome.PASSED, result.outcome)
        assertTrue(device.clicks.isNotEmpty())
    }

    @Test
    fun looseForPackage_mustNotBeUsedByRunner() {
        val target = MediaShadeFixtures.VLC
        val device = FakeMediaCleanupDevice(target).apply {
            // SystemUI-packaged controls that forPackage() might accept, but strict must reject.
            shade = listOf(
                MediaShadeFixtures.node(
                    1,
                    "com.android.systemui",
                    text = "movie.mkv",
                    desc = "Pause",
                    viewId = "media_pause",
                ),
            )
            addPlayingSession(target)
        }
        val loose = MediaNotificationControls.forPackage(device.shade, target)
        assertTrue("loose matcher would see controls", loose.present)
        val strict = MediaNotificationControls.forPackageStrict(device.shade, target)
        assertFalse(strict.present)
        val result = MediaNotificationControlsRunner(device).run(target)
        assertEquals(MediaNotificationControlsRunner.Outcome.UNSUPPORTED, result.outcome)
        assertTrue(device.clicks.isEmpty())
    }
}
