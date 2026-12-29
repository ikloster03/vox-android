package ru.vox.assistant.data.scenarios

import android.content.Context
import java.io.File
import ru.vox.core.debug.VoxDebugLog

object ScenarioBatchReportExporter {
    private const val TAG = "ScenarioReport"

    fun write(
        context: Context,
        summary: ScenarioBatchSummary,
        localeIsRu: Boolean,
    ): File? {
        return try {
            val dir = File(context.cacheDir, ScenarioBatchSummaryFormatter.SHARED_SUBDIR)
            if (!dir.exists()) dir.mkdirs()
            dir.listFiles()?.forEach { it.delete() }
            val file = File(dir, "vox_scenarios_${summary.finishedAtMs}.txt")
            file.writeText(
                ScenarioBatchSummaryFormatter.formatRedacted(summary, localeIsRu),
                Charsets.UTF_8,
            )
            file
        } catch (t: Throwable) {
            VoxDebugLog.e(TAG, "write failed: ${t.stackTraceToString()}")
            null
        }
    }
}
