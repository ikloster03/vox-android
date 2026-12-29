package ru.vox.core.audio.tinyasr

import java.io.File
import java.util.concurrent.atomic.AtomicLong
import ru.vox.core.debug.VoxDebugLog

/**
 * Process-wide TinyASR model cache. Models are heavy; sessions are cheap and per listen.
 */
object TinyAsrModelHolder {

    private const val TAG = "TinyAsrModel"

    data class Paths(val asrTzf: File, val vadOnnx: File)

    @Volatile
    private var modelsHandle: Long = 0L

    @Volatile
    private var loadedPaths: Paths? = null

    @Volatile
    private var lastInitMs: Long = -1L

    @Volatile
    private var lastError: String? = null

    private val lock = Any()

    fun lastInitMs(): Long = lastInitMs

    fun lastError(): String? = lastError

    fun isLoaded(): Boolean = modelsHandle != 0L

    fun loadedModelName(): String? =
        loadedPaths?.asrTzf?.nameWithoutExtension

    /**
     * Ensures models are loaded from [paths]. Returns the native models handle or 0 on failure.
     */
    fun obtain(paths: Paths, threads: Int = preferredThreads()): Long {
        synchronized(lock) {
            val current = loadedPaths
            if (modelsHandle != 0L && current != null &&
                current.asrTzf.absolutePath == paths.asrTzf.absolutePath &&
                current.vadOnnx.absolutePath == paths.vadOnnx.absolutePath
            ) {
                return modelsHandle
            }
            releaseLocked()
            if (!TinyAsrNative.isAvailable()) {
                lastError = TinyAsrNative.loadErrorOrNull() ?: "native_unavailable"
                VoxDebugLog.w(TAG, "obtain failed: $lastError")
                return 0L
            }
            if (!paths.asrTzf.isFile || paths.asrTzf.length() <= 0L) {
                lastError = "asr_missing"
                return 0L
            }
            if (!paths.vadOnnx.isFile || paths.vadOnnx.length() <= 0L) {
                lastError = "vad_missing"
                return 0L
            }
            val t0 = System.currentTimeMillis()
            return try {
                val handle = TinyAsrNative.loadFile(
                    paths.asrTzf.absolutePath,
                    paths.vadOnnx.absolutePath,
                )
                TinyAsrNative.setThreads(handle, threads.coerceIn(1, 4))
                modelsHandle = handle
                loadedPaths = paths
                lastInitMs = System.currentTimeMillis() - t0
                lastError = null
                VoxDebugLog.i(
                    TAG,
                    "loaded model=${paths.asrTzf.name} initMs=$lastInitMs threads=$threads",
                )
                handle
            } catch (t: Throwable) {
                lastInitMs = System.currentTimeMillis() - t0
                lastError = t.javaClass.simpleName
                VoxDebugLog.e(TAG, "load failed: ${t.javaClass.simpleName}: ${t.message}")
                0L
            }
        }
    }

    fun release() {
        synchronized(lock) { releaseLocked() }
    }

    private fun releaseLocked() {
        if (modelsHandle != 0L) {
            TinyAsrNative.freeModels(modelsHandle)
            VoxDebugLog.i(TAG, "freed models")
        }
        modelsHandle = 0L
        loadedPaths = null
    }

    private fun preferredThreads(): Int {
        val cpus = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        return minOf(2, cpus)
    }
}
