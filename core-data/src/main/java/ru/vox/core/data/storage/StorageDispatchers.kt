package ru.vox.core.data.storage

import android.os.Looper
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Shared injectable dispatcher provider (roadmap 10 → 11).
 *
 * Owns the I/O hop used by local storage and exposes [main] / [default] so
 * screen, service, session and application jobs share one provider instead of
 * parallel dispatcher bags. Prefer [onIo] / [onIoSerialized] from coroutines.
 *
 * Nested [blockingIo] / [onIo] on the same thread runs inline so store helpers
 * that re-enter while holding a [java.util.concurrent.locks.ReentrantLock]
 * cannot deadlock the limited [Dispatchers.IO] pool.
 *
 * [blockingIo] / [blockingIoSerialized] remain only for call sites that truly
 * cannot become suspend — keep the debug main-thread guard enabled in DEBUG.
 */
class StorageDispatchers(
    val io: CoroutineDispatcher = Dispatchers.IO,
    val main: CoroutineDispatcher = Dispatchers.Main.immediate,
    val default: CoroutineDispatcher = Dispatchers.Default,
    private val isMainThread: () -> Boolean = {
        Looper.getMainLooper()?.thread === Thread.currentThread()
    },
    /**
     * Invoked from [blockingIo] when the caller is on the main thread and
     * [warnOnMainThread] is enabled. Tests inject this to assert the guard.
     */
    var onMainThreadBridge: ((api: String, stack: String) -> Unit)? = null,
    var warnOnMainThread: Boolean = false,
) {
    private val writeMutex = Mutex()
    private val ioDepth = ThreadLocal<Int>()
    private val serializedDepth = ThreadLocal<Int>()

    /** Process-level owner: SupervisorJob so one failure does not cancel siblings. */
    fun newApplicationScope(parent: Job? = null): CoroutineScope =
        CoroutineScope((parent ?: SupervisorJob()) + io)

    /** Child supervisor for a single overlay / voice session. */
    fun newSessionJob(parent: Job? = null): Job = SupervisorJob(parent)

    fun newSessionScope(parent: Job? = null): CoroutineScope =
        CoroutineScope(newSessionJob(parent) + main)

    private fun depthOf(local: ThreadLocal<Int>): Int = local.get() ?: 0

    suspend fun <T> onIo(block: () -> T): T {
        if (depthOf(ioDepth) > 0) return block()
        // Already off Main (appScope IO / Unconfined tests): run inline so we do not
        // suspend structured workers that previously relied on blocking bridges.
        if (!isMainThread()) return enterIo(block)
        return withContext(io) { enterIo(block) }
    }

    /** Serialize conflicting writes while still hopping off the caller thread. */
    suspend fun <T> onIoSerialized(block: () -> T): T {
        if (depthOf(serializedDepth) > 0) return block()
        if (depthOf(ioDepth) > 0) {
            return writeMutex.withLock { enterSerialized(block) }
        }
        if (!isMainThread()) {
            return writeMutex.withLock {
                enterIo { enterSerialized(block) }
            }
        }
        return withContext(io) {
            writeMutex.withLock {
                enterIo { enterSerialized(block) }
            }
        }
    }

    /**
     * Bridge for call sites that are not yet suspend.
     * Disk work runs on [io]; the caller may wait, but not perform the I/O itself.
     *
     * Uses an outer [runBlocking] event loop plus [withContext] hop so we never
     * park a [Dispatchers.IO] worker inside nested `runBlocking(io)` (pool deadlock).
     * Re-entrant calls already on the I/O path run [block] inline.
     *
     * Prefer suspend [onIo]. Never call from Main UI.
     */
    fun <T> blockingIo(block: () -> T): T {
        warnIfMain("blockingIo")
        if (depthOf(ioDepth) > 0) return block()
        return runBlocking {
            withContext(io) { enterIo(block) }
        }
    }

    fun <T> blockingIoSerialized(block: () -> T): T {
        warnIfMain("blockingIoSerialized")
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

    /** Shared guard for leftover sync facades that cannot become suspend yet. */
    fun warnIfMain(api: String) {
        if (!warnOnMainThread) return
        if (!isMainThread()) return
        val stack = Throwable("storage bridge on main").stackTraceToString()
        onMainThreadBridge?.invoke(api, stack)
        android.util.Log.e(TAG, "$api invoked on main thread — use suspend onIo instead\n$stack")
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

    companion object {
        private const val TAG = "StorageDispatchers"
    }
}
