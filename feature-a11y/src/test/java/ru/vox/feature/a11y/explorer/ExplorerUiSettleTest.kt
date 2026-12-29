package ru.vox.feature.a11y.explorer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExplorerUiSettleTest {

    @Test
    fun waitUntilSettled_withFakeClock_requiresQuietPeriod() {
        var now = 0L
        var fingerprint = "a"
        val sleeps = mutableListOf<Long>()
        val result = ExplorerUiSettle.waitUntilSettled(
            minMs = 100L,
            maxMs = 1_000L,
            quietMs = 200L,
            pollMs = 50L,
            readFingerprint = { fingerprint },
            sleepMs = { ms ->
                sleeps += ms
                now += ms
                if (now >= 150L) fingerprint = "a" // stable
            },
            nowMs = { now },
        )
        assertTrue(result.settled)
        assertTrue(result.elapsedMs >= 100L)
        assertTrue(sleeps.isNotEmpty())
        assertEquals("a", result.fingerprint)
    }

    @Test
    fun waitUntilSettled_zeroMax_isImmediate() {
        val result = ExplorerUiSettle.waitUntilSettled(
            minMs = 300L,
            maxMs = 0L,
            readFingerprint = { "fp" },
            sleepMs = { error("should not sleep") },
            nowMs = { 0L },
        )
        assertTrue(result.settled)
        assertEquals(0L, result.elapsedMs)
    }

    @Test
    fun waitForStableTargetSnapshot_twoEqualHashes() {
        var now = 0L
        var reads = 0
        val snap = ExplorerScreenSnapshot(
            packageName = "com.demo",
            title = "Home",
            nodes = listOf(
                ExplorerNode(id = 1, text = "Tab", isClickable = true, packageName = "com.demo"),
            ),
        )
        val result = ExplorerUiSettle.waitForStableTargetSnapshot(
            timeoutMs = 5_000L,
            quietMs = 500L,
            pollMs = 100L,
            isTargetForeground = { it.packageName == "com.demo" },
            readSnapshot = {
                reads += 1
                snap
            },
            sleepMs = { ms -> now += ms },
            nowMs = { now },
        )
        assertTrue(result.settled)
        assertTrue(reads >= 2)
        assertTrue(result.elapsedMs >= 500L)
    }

    @Test
    fun waitForStableTargetSnapshot_emptyNeverSettles() {
        var now = 0L
        val result = ExplorerUiSettle.waitForStableTargetSnapshot(
            timeoutMs = 300L,
            quietMs = 100L,
            pollMs = 50L,
            isTargetForeground = { it.packageName == "com.demo" },
            readSnapshot = {
                ExplorerScreenSnapshot(packageName = "com.demo", nodes = emptyList())
            },
            sleepMs = { ms -> now += ms },
            nowMs = { now },
        )
        assertFalse(result.settled)
    }

    @Test
    fun waitUntilSettled_capsAtMaxWhenFingerprintNeverQuiets() {
        var now = 0L
        var tick = 0
        val result = ExplorerUiSettle.waitUntilSettled(
            minMs = 50L,
            maxMs = 300L,
            quietMs = 500L,
            pollMs = 50L,
            readFingerprint = {
                tick += 1
                "fp-$tick"
            },
            sleepMs = { ms -> now += ms },
            nowMs = { now },
        )
        assertTrue(result.elapsedMs >= 300L)
        // Cap-out still returns the latest fingerprint so exploration can proceed.
        assertEquals("fp-$tick", result.fingerprint)
    }
}
