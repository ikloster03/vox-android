package ru.vox.assistant.data.mediacleanup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaNotificationControlsTest {

    @Test
    fun fixtures_exposePausePlayNext_forEachPlayer() {
        val cases = listOf(
            MediaShadeFixtures.YOUTUBE to MediaShadeFixtures.youtubeShade(),
            MediaShadeFixtures.VLC to MediaShadeFixtures.vlcShade(),
            MediaShadeFixtures.YA_MUSIC to MediaShadeFixtures.yaMusicShade(),
            MediaShadeFixtures.AUDIOBOOK to MediaShadeFixtures.audiobookShade(),
            MediaShadeFixtures.UNKNOWN_VIDEO to MediaShadeFixtures.unknownAppVideoShade(),
        )
        for ((pkg, nodes) in cases) {
            val controls = MediaNotificationControls.forPackageStrict(nodes, pkg)
            assertTrue(pkg, controls.present)
            assertNotNull(pkg, controls.pause)
            assertNotNull(pkg, controls.next ?: controls.pause)
        }
    }

    @Test
    fun youtubeMiniplayerClose_matchesHelper() {
        val close = MediaNotificationControls.youtubeMiniplayerClose(MediaShadeFixtures.youtubeMiniplayer())
        assertNotNull(close)
        assertTrue(MediaNotificationControls.isCloseControl(close!!))
    }

    @Test
    fun vlcPlayerClose_matchesHelper() {
        val close = MediaNotificationControls.vlcPlayerClose(MediaShadeFixtures.vlcPipPlayer())
        assertNotNull(close)
    }

    @Test
    fun strictMatch_ignoresOtherPackage() {
        val mixed = MediaShadeFixtures.youtubeShade() + MediaShadeFixtures.vlcShade()
        val yt = MediaNotificationControls.forPackageStrict(mixed, MediaShadeFixtures.YOUTUBE)
        assertEquals(MediaShadeFixtures.YOUTUBE, yt.pause?.packageName)
        val empty = MediaNotificationControls.forPackageStrict(MediaShadeFixtures.vlcShade(), MediaShadeFixtures.YOUTUBE)
        assertFalse(empty.present)
    }

    @Test
    fun pausedShade_exposesPlayNotPause() {
        val controls = MediaNotificationControls.forPackageStrict(
            MediaShadeFixtures.yaMusicShade(playing = false),
            MediaShadeFixtures.YA_MUSIC,
        )
        assertNotNull(controls.play)
        assertEquals(null, controls.pause)
    }
}
