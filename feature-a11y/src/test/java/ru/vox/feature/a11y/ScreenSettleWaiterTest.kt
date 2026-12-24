package ru.vox.feature.a11y

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenSettleWaiterTest {

    @Test
    fun none_skipsWait() = runBlocking {
        var reads = 0
        val result = ScreenSettleWaiter.waitUntilSettled(
            mode = ScreenSettleMode.NONE,
            shouldAbort = { false },
            readSignature = {
                reads++
                ScreenSignature("com.app", "fp1")
            },
            delayMs = { error("delay should not run for none") },
            nowMs = { 0L },
        )
        assertEquals(0L, result.elapsedMs)
        assertFalse(result.aborted)
        assertTrue(result.settled)
        assertEquals(1, reads)
    }

    @Test
    fun normal_quietPeriodStabilizesWithinBound() = runBlocking {
        var now = 0L
        var reads = 0
        val result = ScreenSettleWaiter.waitUntilSettled(
            mode = ScreenSettleMode.NORMAL,
            shouldAbort = { false },
            readSignature = {
                reads++
                ScreenSignature("com.app", "stable")
            },
            delayMs = { ms -> now += ms },
            nowMs = { now },
        )
        assertTrue(result.settled)
        assertFalse(result.aborted)
        assertTrue(result.elapsedMs <= ScreenSettlePolicy.forMode(ScreenSettleMode.NORMAL).maxWaitMs)
        assertTrue(reads >= 1)
    }

    @Test
    fun fast_maxBound() = runBlocking {
        var now = 0L
        // Tree keeps changing so waiter hits maxWait.
        var tick = 0
        val result = ScreenSettleWaiter.waitUntilSettled(
            mode = ScreenSettleMode.FAST,
            shouldAbort = { false },
            readSignature = {
                tick++
                ScreenSignature("com.app", "fp$tick")
            },
            delayMs = { ms -> now += ms },
            nowMs = { now },
        )
        assertTrue(result.elapsedMs <= ScreenSettlePolicy.forMode(ScreenSettleMode.FAST).maxWaitMs + 40)
        assertEquals(ScreenSettleMode.FAST, result.mode)
    }

    @Test
    fun pause_abortsImmediately() = runBlocking {
        var now = 0L
        var aborted = false
        val result = ScreenSettleWaiter.waitUntilSettled(
            mode = ScreenSettleMode.NORMAL,
            shouldAbort = { aborted },
            readSignature = { ScreenSignature("com.app", "fp") },
            delayMs = { ms ->
                now += ms
                aborted = true
            },
            nowMs = { now },
        )
        assertTrue(result.aborted)
        assertFalse(result.settled)
    }

    @Test
    fun changeFlags_detectWindowAndApp() {
        val a = ScreenSignature("com.a", "tree1")
        val b = ScreenSignature("com.a", "tree2")
        val c = ScreenSignature("com.b", "tree2")
        val sameTree = ScreenChangeFlags.compare(a, b)
        assertTrue(sameTree.windowChanged)
        assertFalse(sameTree.appChanged)
        val app = ScreenChangeFlags.compare(b, c)
        assertTrue(app.windowChanged)
        assertTrue(app.appChanged)
        val same = ScreenChangeFlags.compare(a, ScreenSignature("com.a", "tree1"))
        assertFalse(same.windowChanged)
        assertFalse(same.appChanged)
    }

    @Test
    fun deliveryOutcome_fromDispatched() {
        assertEquals(DeliveryOutcome.SENT, DeliveryOutcome.fromDispatched(true, true))
        assertEquals(DeliveryOutcome.NOT_SENT, DeliveryOutcome.fromDispatched(false, true))
        assertEquals(DeliveryOutcome.NOT_SENT, DeliveryOutcome.fromDispatched(false, false))
    }

    @Test
    fun parseSettleMode() {
        assertEquals(ScreenSettleMode.NORMAL, ScreenSettleMode.parse(null))
        assertEquals(ScreenSettleMode.FAST, ScreenSettleMode.parse("fast"))
        assertEquals(ScreenSettleMode.NONE, ScreenSettleMode.parse("none"))
    }
}
