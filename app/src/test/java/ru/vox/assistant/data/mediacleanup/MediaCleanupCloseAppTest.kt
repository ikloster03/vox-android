package ru.vox.assistant.data.mediacleanup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaCleanupCloseAppTest {

    @Test
    fun close_viaRecentsDismiss_verified() {
        val pkg = HyperOsRecentsFixtures.VLC
        val device = FakeMediaCleanupDevice(pkg).apply {
            foreground = pkg
            recentsPackages += pkg
            recentsPackages += HyperOsRecentsFixtures.YOUTUBE
            recents = HyperOsRecentsFixtures.twoAppRecents()
        }
        val report = MediaCleanupRunner(device).cleanup(pkg, MediaCleanupSnapshot.EMPTY)
        assertEquals(MediaTriState.YES, report.appClosed)
        assertEquals(RecentsDismissPolicy.CLOSED_VIA_RECENTS, report.closedVia)
        assertFalse(report.failed)
        assertFalse(pkg in device.recentsPackages)
        assertTrue(HyperOsRecentsFixtures.YOUTUBE in device.recentsPackages)
        assertTrue(device.kills >= 1)
        assertTrue(device.recentsOpens >= 1)
    }

    @Test
    fun alreadyBackground_alone_isNotSuccessWithoutVerify() {
        val pkg = "com.example.player"
        val device = FakeMediaCleanupDevice(pkg).apply {
            foreground = "com.android.launcher"
            recentsPackages += pkg
            dismissRecentsResult = false
        }
        val report = MediaCleanupRunner(device).cleanup(pkg, MediaCleanupSnapshot.EMPTY)
        assertTrue(report.detail.contains("already_background"))
        assertEquals(MediaTriState.NO, report.appClosed)
        assertTrue(report.failed)
        assertEquals(RecentsDismissPolicy.CLOSED_VIA_NONE, report.closedVia)
    }

    @Test
    fun voxPackage_neverDismissed() {
        val device = FakeMediaCleanupDevice(HyperOsRecentsFixtures.VOX).apply {
            foreground = HyperOsRecentsFixtures.VOX
            ownPackage = HyperOsRecentsFixtures.VOX
            recentsPackages += HyperOsRecentsFixtures.VOX
        }
        val report = MediaCleanupRunner(device).cleanup(HyperOsRecentsFixtures.VOX, MediaCleanupSnapshot.EMPTY)
        assertTrue(report.detail.contains(RecentsDismissPolicy.REASON_VOX_SKIPPED))
        assertEquals(0, device.kills)
        assertTrue(HyperOsRecentsFixtures.VOX in device.recentsPackages)
    }

    @Test
    fun clearAll_neverPressed_onlyTargetDismissed() {
        val pkg = HyperOsRecentsFixtures.VLC
        val device = FakeMediaCleanupDevice(pkg).apply {
            foreground = pkg
            recentsPackages += setOf(pkg, HyperOsRecentsFixtures.YOUTUBE)
            recents = HyperOsRecentsFixtures.twoAppRecents()
        }
        MediaCleanupRunner(device).cleanup(pkg, MediaCleanupSnapshot.EMPTY)
        assertFalse(device.clicks.any { it.contains("очистить", ignoreCase = true) || it.contains("clear all", ignoreCase = true) })
        assertTrue(HyperOsRecentsFixtures.YOUTUBE in device.recentsPackages)
    }
}
