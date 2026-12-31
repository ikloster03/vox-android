package ru.vox.core.data.storage

import android.os.Looper
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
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
 * Nested [onIo] on the same thread runs inline so store helpers that re-enter
 * while holding a [java.util.concurrent.locks.ReentrantLock] cannot deadlock
 * the limited [Dispatchers.IO] pool.
 *
 * Sync facades that still call [warnIfMain] must not run on the main looper
 * in production overlay stop/pause/cancel paths — durable Plan writes belong
 * on [newApplicationScope].
 */
class StorageDispatchers(
    val io: CoroutineDispatcher = Dispatchers.IO,
    val main: CoroutineDispatcher = Dispatchers.Main.immediate,
    val default: CoroutineDispatcher = Dispatchers.Default,
    private val isMainThread: () -> Boolean = {
        Looper.getMainLooper()?.thread === Thread.currentThread()
    },
    /**
     * Invoked from [warnIfMain] when the caller is on the main thread and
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

    /** Shared guard for leftover sync facades that cannot become suspend yet. */
    fun warnIfMain(api: String) {
        if (!warnOnMainThread) return
        if (!isMainThread()) return
        val stack = Throwable().stackTraceToString()
        onMainThreadBridge?.invoke(api, stack)
            ?: android.util.Log.e(
                "StorageDispatchers",
                "main-thread storage bridge api=$api\n$stack",
            )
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
