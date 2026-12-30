package ru.vox.assistant.data.explorer

import java.io.File
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import ru.vox.core.debug.VoxDebugLog
import ru.vox.feature.a11y.explorer.ExplorerStatusClassifier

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
            val raw = file.readText(Charsets.UTF_8)
            if (raw.contains(LEGACY_STATUS)) {
                migrateLegacy(raw)
            } else {
                json.decodeFromString<ExplorerBatchSummary>(raw)
            }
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

    /** Rewrites summaries saved before the retired status was removed. */
    private fun migrateLegacy(raw: String): ExplorerBatchSummary {
        val root = json.parseToJsonElement(raw).jsonObject
        val results = root["results"]?.jsonArray.orEmpty().map { element ->
            val item = element.jsonObject
            if (item["status"]?.jsonPrimitive?.content != LEGACY_STATUS) return@map element
            val stalled = item["detail"]?.jsonPrimitive?.contentOrNull == ExplorerBatchDriver.STALL_REASON
            val patched = item.toMutableMap()
            if (stalled) {
                patched["status"] = JsonPrimitive(ExplorerBatchAppStatus.FAILED.name)
            } else {
                patched["status"] = JsonPrimitive(ExplorerBatchAppStatus.BUDGET_REACHED.name)
                patched["detail"] = JsonPrimitive(ExplorerStatusClassifier.REASON_TIME_BUDGET)
            }
            JsonObject(patched)
        }
        val summary = json.decodeFromJsonElement<ExplorerBatchSummary>(
            JsonObject(root + ("results" to JsonArray(results))),
        )
        val finished = summary.batchStatus == ExplorerBatchStatus.COMPLETED ||
            summary.batchStatus == ExplorerBatchStatus.COMPLETED_WITH_ERRORS
        return summary.copy(
            batchStatus = if (finished) {
                ExplorerBatchSummary.aggregateStatus(summary.results)
            } else {
                summary.batchStatus
            },
            statusCounts = ExplorerBatchSummary.countStatuses(summary.results),
        )
    }

    companion object {
        const val FILE_NAME = "explorer_batch_summary.json"
        private const val LEGACY_STATUS = "TIMEOUT"
        private const val TAG = "ExplorerBatchStore"
    }
}
