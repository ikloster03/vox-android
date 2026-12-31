package ru.vox.core.data.storage

import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Debounced, revision-ordered async writer.
 *
 * - Callers stay responsive: [submit] returns immediately after bumping the revision.
 * - A late slow write never overwrites a newer accepted revision.
 * - Dirty/clean callbacks fire only for the matching revision.
 */
class RevisionOrderedWriter<T>(
    private val scope: CoroutineScope,
    private val dispatchers: StorageDispatchers,
    private val debounceMs: Long = 450L,
    private val commit: suspend (T) -> Unit,
) {
    private val revision = AtomicLong(0L)
    private val lastWritten = AtomicLong(0L)
    private val writeMutex = Mutex()
    private var debounceJob: Job? = null

    val currentRevision: Long get() = revision.get()
    val lastWrittenRevision: Long get() = lastWritten.get()

    /**
     * Queue [payload] for a debounced commit.
     * @return the revision assigned to this payload.
     */
    fun submit(
        payload: T,
        onAccepted: ((revision: Long) -> Unit)? = null,
        onCommitted: ((revision: Long) -> Unit)? = null,
    ): Long {
        val rev = revision.incrementAndGet()
        onAccepted?.invoke(rev)
        debounceJob?.cancel()
        debounceJob = scope.launch(dispatchers.io) {
            delay(debounceMs)
            writeMutex.withLock {
                if (rev < lastWritten.get()) return@withLock
                commit(payload)
                lastWritten.set(rev)
            }
            if (rev == revision.get()) {
                onCommitted?.invoke(rev)
            }
        }
        return rev
    }

    /** Flush the latest payload immediately (still revision-ordered). */
    fun submitNow(payload: T, onCommitted: ((revision: Long) -> Unit)? = null): Long {
        val rev = revision.incrementAndGet()
        debounceJob?.cancel()
        debounceJob = scope.launch(dispatchers.io) {
            writeMutex.withLock {
                if (rev < lastWritten.get()) return@withLock
                commit(payload)
                lastWritten.set(rev)
            }
            if (rev == revision.get()) {
                onCommitted?.invoke(rev)
            }
        }
        return rev
    }

    fun cancel() {
        debounceJob?.cancel()
        debounceJob = null
    }
}
