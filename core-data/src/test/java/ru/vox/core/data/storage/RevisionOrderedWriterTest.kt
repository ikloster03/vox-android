package ru.vox.core.data.storage

import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RevisionOrderedWriterTest {

    @Test
    fun delayedWrites_keepSubmitNonBlocking_andLastRevisionWins() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val storage = StorageDispatchers(io = dispatcher)
        val scope = TestScope(dispatcher)
        val commits = CopyOnWriteArrayList<String>()
        var clearedDirtyFor: Long? = null

        val writer = RevisionOrderedWriter(
            scope = scope,
            dispatchers = storage,
            debounceMs = 450L,
            commit = { payload: String ->
                // Slow storage: later revisions must still win after settle.
                delay(1_000)
                commits += payload
            },
        )

        val r1 = writer.submit(
            payload = "draft-1",
            onAccepted = { },
            onCommitted = { clearedDirtyFor = it },
        )
        // Editor stays responsive: more typing before debounce fires.
        val r2 = writer.submit(
            payload = "draft-2",
            onAccepted = { },
            onCommitted = { clearedDirtyFor = it },
        )
        assertTrue(r2 > r1)
        assertTrue(commits.isEmpty())

        advanceTimeBy(450)
        advanceUntilIdle()

        assertEquals(listOf("draft-2"), commits.toList())
        assertEquals(r2, writer.lastWrittenRevision)
        assertEquals(r2, clearedDirtyFor)
    }

    @Test
    fun lateInFlightWrite_skipsWhenNewerRevisionAlreadyCommitted() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val storage = StorageDispatchers(io = dispatcher)
        val scope = TestScope(dispatcher)
        val commits = CopyOnWriteArrayList<String>()

        val writer = RevisionOrderedWriter(
            scope = scope,
            dispatchers = storage,
            debounceMs = 0L,
            commit = { payload: String ->
                commits += "start:$payload"
                delay(500)
                commits += "end:$payload"
            },
        )

        val first = writer.submitNow("old")
        advanceTimeBy(1)
        assertEquals(listOf("start:old"), commits.toList())

        // Newer revision while first is still in flight.
        val second = writer.submitNow("new")
        assertTrue(second > first)
        advanceUntilIdle()

        assertEquals("end:new", commits.last())
        assertEquals(listOf("start:old", "end:old", "start:new", "end:new"), commits.toList())
        // Stale completion must not be the last durable write.
        assertEquals(second, writer.lastWrittenRevision)
    }
}
