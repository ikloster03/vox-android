package ru.vox.core.data.storage

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Minimal injectable I/O dispatcher for local storage (roadmap 10/24).
 *
 * Roadmap 11 may widen this into shared session/app coroutine owners; keep the
 * surface small so those scopes can wrap the same [io] dispatcher.
 *
 * Nested [blockingIo] / [onIo] on the same thread runs inline so store helpers
 * that re-enter while holding a [java.util.concurrent.locks.ReentrantLock]
 * cannot deadlock the limited [Dispatchers.IO] pool.
 */
class StorageDispatchers(val io: CoroutineDispatcher = Dispatchers.IO) {
    private val writeMutex = Mutex()
    private val ioDepth = ThreadLocal<Int>()
    private val serializedDepth = ThreadLocal<Int>()

    private fun depthOf(local: ThreadLocal<Int>): Int = local.get() ?: 0

    suspend fun <T> onIo(block: () -> T): T {
        if (depthOf(ioDepth) > 0) return block()
        return withContext(io) { enterIo(block) }
    }

    /** Serialize conflicting writes while still hopping off the caller thread. */
    suspend fun <T> onIoSerialized(block: () -> T): T {
        if (depthOf(serializedDepth) > 0) return block()
        if (depthOf(ioDepth) > 0) {
            return writeMutex.withLock { enterSerialized(block) }
        }
        return withContext(io) {
            writeMutex.withLock {
                enterIo { enterSerialized(block) }
            }
        }
    }

    /**
     * Bridge for call sites that are not yet suspend (agent coordinators).
     * Disk work runs on [io]; the caller may wait, but not perform the I/O itself.
     *
     * Uses an outer [runBlocking] event loop plus [withContext] hop so we never
     * park a [Dispatchers.IO] worker inside nested `runBlocking(io)` (pool deadlock).
     * Re-entrant calls already on the I/O path run [block] inline.
     */
    fun <T> blockingIo(block: () -> T): T {
        if (depthOf(ioDepth) > 0) return block()
        return runBlocking {
            withContext(io) { enterIo(block) }
        }
    }

    fun <T> blockingIoSerialized(block: () -> T): T {
        if (depthOf(serializedDepth) > 0) return block()
        return runBlocking {
            if (depthOf(ioDepth) > 0) {
                writeMutex.withLock { enterSerialized(block) }
            } else {
                withContext(io) {
                    writeMutex.withLock {
                        enterIo { enterSerialized(block) }
                    }
                }
            }
        }
    }

    private fun <T> enterIo(block: () -> T): T {
        val depth = depthOf(ioDepth)
        ioDepth.set(depth + 1)
        return try {
            block()
        } finally {
            ioDepth.set(depth)
        }
    }

    private fun <T> enterSerialized(block: () -> T): T {
        val depth = depthOf(serializedDepth)
        serializedDepth.set(depth + 1)
        return try {
            block()
        } finally {
            serializedDepth.set(depth)
        }
    }
}
