package ru.vox.core.audio.tinyasr

import java.io.File
import ru.vox.core.debug.VoxDebugLog

data class TinyAsrModelFiles(val asr: File, val vad: File) {
    val modelName: String
        get() = asr.nameWithoutExtension
}

/**
 * Keeps one TinyASR model in memory. Native sessions borrow the model, so it is freed only after
 * every [Lease] is closed; [evict] during a live session defers the free.
 */
class TinyAsrModelHolder(
    val backend: TinyAsrBackend = TinyAsrNative,
    private val threads: Int = Runtime.getRuntime().availableProcessors().coerceIn(1, 2),
) {
    private inner class Loaded(
        val files: TinyAsrModelFiles,
        val modifiedAt: Long,
        val handle: Long,
        val initMs: Long,
    ) {
        var leases = 0
        var retired = false
    }

    /** Right to use the loaded model. Free sessions before closing the lease. */
    class Lease internal constructor(
        val handle: Long,
        val initMs: Long,
        private val onClose: () -> Unit,
    ) : AutoCloseable {
        private var closed = false

        @Synchronized
        override fun close() {
            if (closed) return
            closed = true
            onClose()
        }
    }

    /** Serializes slow loads. */
    private val loadLock = Any()

    /** Guards bookkeeping only, so [evict] never waits for a load. */
    private val lock = Any()
    private var current: Loaded? = null
    private var generation = 0

    val isLoaded: Boolean
        get() = synchronized(lock) { current != null }

    fun acquire(files: TinyAsrModelFiles): Lease = synchronized(loadLock) {
        if (!backend.isAvailable()) {
            throw TinyAsrException("native_unavailable", backend.unavailableReason)
        }
        if (!isUsable(files.asr) || !isUsable(files.vad)) {
            throw TinyAsrException("model_missing")
        }
        val modifiedAt = files.asr.lastModified()
        val startedGeneration = synchronized(lock) {
            val cached = current
            if (cached != null) {
                if (cached.files == files && cached.modifiedAt == modifiedAt) return lease(cached)
                retire(cached)
                current = null
            }
            generation
        }

        val startedAt = System.nanoTime()
        val handle = backend.load(files.asr.absolutePath, files.vad.absolutePath, threads)
        val initMs = (System.nanoTime() - startedAt) / 1_000_000
        VoxDebugLog.i(TAG, "model=${files.modelName} loaded initMs=$initMs threads=$threads")

        synchronized(lock) {
            val loaded = Loaded(files, modifiedAt, handle, initMs)
            if (generation == startedGeneration) {
                current = loaded
            } else {
                loaded.retired = true
            }
            lease(loaded)
        }
    }

    fun evict() {
        synchronized(lock) {
            generation++
            current?.let(::retire)
            current = null
        }
    }

    private fun lease(loaded: Loaded): Lease {
        loaded.leases++
        return Lease(loaded.handle, loaded.initMs) {
            synchronized(lock) {
                loaded.leases--
                if (loaded.retired && loaded.leases == 0) free(loaded)
            }
        }
    }

    private fun retire(loaded: Loaded) {
        loaded.retired = true
        if (loaded.leases == 0) free(loaded)
    }

    private fun free(loaded: Loaded) {
        backend.free(loaded.handle)
        VoxDebugLog.i(TAG, "model=${loaded.files.modelName} unloaded")
    }

    private fun isUsable(file: File): Boolean = file.isFile && file.length() > 0L

    companion object {
        private const val TAG = "TinyAsrModel"

        /** Process-wide cache shared by every assistant surface. */
        val shared: TinyAsrModelHolder by lazy { TinyAsrModelHolder() }
    }
}
