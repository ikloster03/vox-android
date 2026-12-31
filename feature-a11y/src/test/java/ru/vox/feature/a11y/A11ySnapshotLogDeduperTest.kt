package ru.vox.feature.a11y

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class A11ySnapshotLogDeduperTest {

    @Test
    fun suppressesIdenticalSystemUiEmptySnapshots() {
        var now = 1_000L
        val deduper = A11ySnapshotLogDeduper(
            minRepeatIntervalMs = 60_000L,
            nowMs = { now },
        )
        val sig = A11ySnapshotLogDeduper.Signature(
            packageName = "com.android.systemui",
            windowCount = 1,
            nodeCount = 0,
            bytes = 2,
        )
        val first = deduper.evaluate(sig)
        assertTrue(first.shouldLog)
        assertTrue(first.message.contains("com.android.systemui"))
        assertTrue(first.message.contains("nodes≈0"))

        now += 4_000L
        val second = deduper.evaluate(sig)
        assertFalse(second.shouldLog)

        now += 4_000L
        assertFalse(deduper.evaluate(sig).shouldLog)

        // Transition to a different package must log immediately.
        now += 1_000L
        val home = deduper.evaluate(
            sig.copy(packageName = "com.miui.home", nodeCount = 43, bytes = 6946),
        )
        assertTrue(home.shouldLog)
        assertTrue(home.message.contains("com.miui.home"))
        assertTrue(home.message.contains("skipped"))
    }

    @Test
    fun emitsPeriodicSummaryAfterInterval() {
        var now = 0L
        val deduper = A11ySnapshotLogDeduper(
            minRepeatIntervalMs = 60_000L,
            nowMs = { now },
        )
        val sig = A11ySnapshotLogDeduper.Signature(
            packageName = "com.android.systemui",
            windowCount = 1,
            nodeCount = 0,
            bytes = 2,
        )
        assertTrue(deduper.evaluate(sig).shouldLog)
        now = 30_000L
        assertFalse(deduper.evaluate(sig).shouldLog)
        now = 60_000L
        val summary = deduper.evaluate(sig)
        assertTrue(summary.shouldLog)
        assertTrue(summary.message.contains("repeated"))
    }
}
