package ru.vox.assistant.device

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenSnapshotWaiterTest {

    @Test
    fun countsNodes() {
        assertEquals(0, ScreenSnapshotWaiter.nodeCount("[]"))
        assertEquals(2, ScreenSnapshotWaiter.nodeCount("""[{"id":1},{"id":2}]"""))
        assertTrue(ScreenSnapshotWaiter.isEmptySnapshot("[]"))
    }

    @Test
    fun waitsUntilNonEmptySnapshot() = runBlocking {
        val attempts = AtomicInteger(0)
        val json = ScreenSnapshotWaiter.awaitNonEmpty(
            read = {
                val n = attempts.incrementAndGet()
                if (n < 3) "[]" else """[{"id":1,"text":"Мама"}]"""
            },
            timeoutMs = 2_000,
            pollMs = 50,
        )
        assertTrue(ScreenSnapshotWaiter.nodeCount(json) >= 1)
        assertTrue(attempts.get() >= 3)
    }

    @Test
    fun returnsEmptyWhenTimeout() = runBlocking {
        val json = ScreenSnapshotWaiter.awaitNonEmpty(
            read = { "[]" },
            timeoutMs = 200,
            pollMs = 50,
        )
        assertEquals("[]", json)
    }

    @Test
    fun awaitUntil_stopsWhenPredicateMatches() = runBlocking {
        val attempts = AtomicInteger(0)
        val value = ScreenSnapshotWaiter.awaitUntil(
            read = { attempts.incrementAndGet() },
            predicate = { it >= 3 },
            timeoutMs = 2_000,
            pollMs = 20,
        )
        assertEquals(3, value)
        assertTrue(attempts.get() >= 3)
    }
}
