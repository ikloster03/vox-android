package ru.vox.assistant.data.mediacleanup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.assistant.data.mediacleanup.HyperOsRecentsFixtures as F
import ru.vox.assistant.data.mediacleanup.RecentsDismissPolicy as P

class MediaCleanupCloseAppTest {

    private fun device(mode: F.Dismiss = F.Dismiss.SWIPE_ONLY) = FakeMediaCleanupDevice(F.VLC).apply {
        foreground = F.VLC
        recentsPackages.clear()
        recentsPackages += listOf(F.VOX, F.VLC, F.YOUTUBE)
        recentsDismiss = mode
    }

    @Test
    fun everyDismissMethod_closesOnlyTargetAndVerifies() {
        for (mode in F.Dismiss.entries) {
            val d = device(mode)
            val report = MediaCleanupRunner(d).cleanup(F.VLC, MediaCleanupSnapshot.EMPTY)
            assertEquals(mode.name, MediaTriState.YES, report.appClosed)
            assertEquals(P.CLOSED_VIA_RECENTS, report.closedVia)
            assertFalse(report.failed)
            assertEquals(listOf(F.VOX, F.YOUTUBE), d.recentsPackages.toList())
            assertEquals(1, d.recentsActions.size)
            assertTrue(d.recentsActions.single().endsWith(F.VLC))
            assertEquals(1, d.kills)
            assertEquals(2, d.recentsOpens)
        }
    }

    @Test
    fun missingCard_isFailure() {
        val d = device().apply { recentsPackages.remove(F.VLC) }
        val report = MediaCleanupRunner(d).closeApp(F.VLC)
        assertEquals(MediaTriState.NO, report.appClosed)
        assertEquals(P.CLOSED_VIA_NONE, report.closedVia)
        assertTrue(report.wireDetail().startsWith(P.REASON_CARD_NOT_FOUND))
        assertTrue(report.failed)
        assertTrue(d.recentsActions.isEmpty())
    }

    @Test
    fun stuckCard_isDismissFailed() {
        val d = device().apply { recentsStuck = true }
        val report = MediaCleanupRunner(d).cleanup(F.VLC, MediaCleanupSnapshot.EMPTY)
        assertEquals(MediaTriState.NO, report.appClosed)
        assertEquals(P.CLOSED_VIA_NONE, report.closedVia)
        assertTrue(report.wireDetail().startsWith(P.REASON_DISMISS_FAILED))
        assertTrue(report.failed)
    }

    @Test
    fun unavailableRecents_isFailure() {
        val d = device().apply { recentsUnavailable = true }
        val report = MediaCleanupRunner(d).closeApp(F.VLC)
        assertEquals(MediaTriState.NO, report.appClosed)
        assertTrue(report.detail.contains(P.REASON_UNAVAILABLE))
    }

    @Test
    fun killOnly_reportsKillBg() {
        val d = device().apply {
            recentsStuck = true
            killRemovesCard = true
        }
        val report = MediaCleanupRunner(d).closeApp(F.VLC)
        assertEquals(MediaTriState.YES, report.appClosed)
        assertEquals(P.CLOSED_VIA_KILL, report.closedVia)
    }

    @Test
    fun runningProcess_isFailure() {
        val d = device().apply { processRunning = true }
        val report = MediaCleanupRunner(d).closeApp(F.VLC)
        assertEquals(MediaTriState.NO, report.appClosed)
        assertTrue(report.detail.contains(P.REASON_PROCESS_RUNNING))
    }

    @Test
    fun voxPackage_neverDismissed() {
        val d = FakeMediaCleanupDevice(F.VOX)
        val report = MediaCleanupRunner(d).closeApp(F.VOX)
        assertEquals(MediaTriState.NA, report.appClosed)
        assertEquals(P.CLOSED_VIA_NONE, report.closedVia)
        assertFalse(report.failed)
        assertEquals(0, d.kills)
        assertEquals(0, d.recentsOpens)
    }
}
