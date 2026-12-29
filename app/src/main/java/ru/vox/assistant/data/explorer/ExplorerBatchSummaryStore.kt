package ru.vox.assistant.data.explorer

import java.io.File
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ru.vox.core.debug.VoxDebugLog

/**
 * Durable checkpoint of the latest batch summary.
 * A summary still marked RUNNING on load means the process died mid-batch.
 */
class ExplorerBatchSummaryStore(private val file: File) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Synchronized
    fun save(summary: ExplorerBatchSummary) {
        try {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(json.encodeToString(summary), Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(tmp.readText(Charsets.UTF_8), Charsets.UTF_8)
                tmp.delete()
            }
        } catch (t: Throwable) {
            VoxDebugLog.e(TAG, "save failed: ${t.stackTraceToString()}")
        }
    }

    @Synchronized
    fun load(): ExplorerBatchSummary? {
        if (!file.exists()) return null
        return try {
            json.decodeFromString<ExplorerBatchSummary>(file.readText(Charsets.UTF_8))
        } catch (t: Throwable) {
            VoxDebugLog.e(TAG, "load failed: ${t.stackTraceToString()}")
            null
        }
    }

    /** Loads the last summary, turning an orphaned RUNNING batch into INTERRUPTED. */
    @Synchronized
    fun recover(): ExplorerBatchSummary? {
        val stored = load() ?: return null
        if (stored.batchStatus != ExplorerBatchStatus.RUNNING) return stored
        val interrupted = stored.copy(batchStatus = ExplorerBatchStatus.INTERRUPTED)
        save(interrupted)
        VoxDebugLog.w(TAG, "orphaned batch recovered as INTERRUPTED explored=${stored.exploredCount}")
        return interrupted
    }

    companion object {
        const val FILE_NAME = "explorer_batch_summary.json"
        private const val TAG = "ExplorerBatchStore"
    }
}
