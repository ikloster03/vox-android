package ru.vox.feature.a11y.explorer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExplorerUiSettleTest {

    private var now = 0L

    private fun snap(pkg: String = "com.demo", nodes: Int = 1) = ExplorerScreenSnapshot(
        packageName = pkg,
        title = "Home",
        nodes = (1..nodes).map {
            ExplorerNode(id = it, text = "Tab $it", isClickable = true, packageName = pkg)
        },
    )

    private fun settle(events: () -> Long?) = ExplorerUiSettle.waitUntilSettled(
        readEventCount = events,
        readFingerprint = { error("event source should be used") },
        sleepMs = { now += it },
        nowMs = { now },
    )

    @Test
    fun idleUi_settlesAtMinimum() {
        val result = settle { 0L }
        assertTrue(result.settled)
        assertEquals(300L, result.elapsedMs)
    }

    @Test
    fun contentEvents_extendSettleUntilQuiet() {
        // Events keep arriving until 800 ms.
        val result = settle { now.coerceAtMost(800L) / 50L }
        assertTrue(result.settled)
        assertEquals(1_100L, result.elapsedMs)
    }

    @Test
    fun endlessEvents_stopAtMaximum() {
        val result = settle { now }
        assertFalse(result.settled)
        assertEquals(2_500L, result.elapsedMs)
    }

    @Test
    fun withoutEventSource_fallsBackToFingerprint() {
        val result = ExplorerUiSettle.waitUntilSettled(
            readFingerprint = { if (now < 500L) "n$now" else "stable" },
            sleepMs = { now += it },
            nowMs = { now },
        )
        assertTrue(result.settled)
        assertEquals(800L, result.elapsedMs)
    }

    @Test
    fun abort_stopsWaiting() {
        val result = ExplorerUiSettle.waitUntilSettled(
            readEventCount = { now },
            readFingerprint = { null },
            sleepMs = { now += it },
            nowMs = { now },
            shouldAbort = { now >= 100L },
        )
        assertTrue(result.aborted)
        assertEquals(100L, result.elapsedMs)
    }

    @Test
    fun waitUntilSettled_zeroMax_isImmediate() {
        val result = ExplorerUiSettle.waitUntilSettled(
            maxMs = 0L,
            readFingerprint = { "fp" },
            sleepMs = { error("should not sleep") },
            nowMs = { 0L },
        )
        assertTrue(result.settled)
        assertEquals(0L, result.elapsedMs)
    }

    @Test
    fun firstSnapshot_waitsForTargetAndNonEmptyTree() {
        val result = ExplorerUiSettle.waitForStableTargetSnapshot(
            isTargetForeground = { it.packageName == "com.demo" },
            readSnapshot = {
                when {
                    now < 300L -> snap("com.miui.home")
                    now < 900L -> snap(nodes = 0)
                    else -> snap(nodes = 3)
                }
            },
            sleepMs = { now += it },
            nowMs = { now },
        )
        assertTrue(result.settled)
        assertEquals(3, result.snapshot!!.nodes.size)
        assertTrue(result.elapsedMs in 1_500L..1_800L)
    }

    @Test
    fun firstSnapshot_emptyTimesOut() {
        val result = ExplorerUiSettle.waitForStableTargetSnapshot(
            isTargetForeground = { it.packageName == "com.demo" },
            readSnapshot = { snap(nodes = 0) },
            sleepMs = { now += it },
            nowMs = { now },
        )
        assertFalse(result.settled)
        assertEquals(5_000L, result.elapsedMs)
    }
}
