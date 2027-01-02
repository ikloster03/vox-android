package ru.vox.assistant.data.mediacleanup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.feature.a11y.RecentsNode
import ru.vox.assistant.data.mediacleanup.profile.HyperOsRecentsStrategy
import ru.vox.assistant.data.scenarios.profile.ScenarioStrategyTier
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
    fun lostOverviewDuringVerification_isNotAConfirmedClose() {
        val fake = device()
        val device = object : MediaCleanupDevice by fake {
            private var lostOverview = false
            override fun scrollRecents(container: RecentsNode, forward: Boolean): Boolean {
                lostOverview = fake.recentsOpens >= 2
                return lostOverview
            }

            override fun recentsSnapshot() =
                if (lostOverview) F.homeScreen() else fake.recentsSnapshot()
        }
        val report = MediaCleanupRunner(device).closeApp(F.VLC)
        assertEquals(MediaTriState.NO, report.appClosed)
        assertTrue(report.detail.contains(P.REASON_VERIFY_FAILED))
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
    fun missingCard_withoutProcessConfirm_isUnverified() {
        val d = device().apply {
            recentsPackages.remove(F.VLC)
            processRunning = null
        }
        val report = MediaCleanupRunner(d).closeApp(F.VLC)
        assertEquals(MediaTriState.NO, report.appClosed)
        assertEquals(P.CLOSED_VIA_NONE, report.closedVia)
        assertTrue(report.wireDetail().contains(P.REASON_NOT_IN_RECENTS_UNVERIFIED))
        assertTrue(report.wireDetail().contains("process=unknown"))
        assertTrue(report.wireDetail().contains("scan_end="))
        assertTrue(report.failed)
        assertTrue(d.recentsActions.isEmpty())
    }

    @Test
    fun missingCard_fullScanAndProcessDead_isNotInRecents() {
        val d = device().apply {
            recentsPackages.remove(F.VLC)
            processRunning = false
        }
        val report = MediaCleanupRunner(d).closeApp(F.VLC)
        assertEquals(MediaTriState.YES, report.appClosed)
        assertEquals(P.CLOSED_VIA_NOT_IN_RECENTS, report.closedVia)
        assertTrue(report.wireDetail().contains(P.REASON_NOT_IN_RECENTS))
        assertTrue(report.wireDetail().contains("process=no"))
        assertFalse(report.failed)
    }

    @Test
    fun missingCard_withWindow_isUnverified() {
        val d = device().apply {
            recentsPackages.remove(F.VLC)
            windows += MediaWindowInfo(F.VLC, isPip = false, isFloating = true)
            processRunning = null
        }
        val report = MediaCleanupRunner(d).closeApp(F.VLC)
        assertEquals(MediaTriState.NO, report.appClosed)
        assertEquals(P.CLOSED_VIA_NONE, report.closedVia)
        assertTrue(report.wireDetail().contains(P.REASON_NOT_IN_RECENTS_UNVERIFIED))
        assertTrue(report.failed)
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
    fun horizontalScroll_revealsOffScreenCard() {
        val d = device().apply {
            recentsOffScreen += F.YOUTUBE
        }
        val closer = AppCloser(d, HyperOsRecentsStrategy(ScenarioStrategyTier.OEM_VERIFIED))
        val out = closer.close(F.YOUTUBE, F.label(F.YOUTUBE))
        assertTrue(out.closed == true)
        assertEquals(1, d.recentsScrolls)
        assertEquals(listOf(F.VOX, F.VLC), d.recentsPackages.toList())
    }

    @Test
    fun sweep_dismissesOnlyGivenPackages() {
        val d = device().apply { recentsPackages += F.CLOCK }
        val closer = AppCloser(d, HyperOsRecentsStrategy(ScenarioStrategyTier.OEM_VERIFIED))
        val left = closer.sweep(mapOf(F.VLC to null, F.CLOCK to null, F.VOX to null))
        assertEquals(emptyList<String>(), left)
        assertEquals(listOf(F.VOX, F.YOUTUBE), d.recentsPackages.toList())
    }

    @Test
    fun sweep_dismissesSamePackageOnNextPage() {
        val d = device().apply { nextPage += F.VLC }
        val closer = AppCloser(d, HyperOsRecentsStrategy(ScenarioStrategyTier.OEM_VERIFIED))
        assertEquals(emptyList<String>(), closer.sweep(mapOf(F.VLC to null)))
        assertEquals(listOf(F.VOX, F.YOUTUBE), d.recentsPackages.toList())
        assertEquals(2, d.recentsActions.count { it == "swipe:${F.VLC}" })
    }

    @Test
    fun sweep_reportsCardsLeftOpen() {
        val d = device().apply { recentsStuck = true }
        assertEquals(listOf(F.VLC), AppCloser(d).sweep(mapOf(F.VLC to null)))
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
