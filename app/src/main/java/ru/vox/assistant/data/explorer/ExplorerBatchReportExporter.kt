package ru.vox.assistant.data.explorer

import java.io.File

/**
 * Writes anonymized batch explorer reports into cache for FileProvider sharing.
 */
object ExplorerBatchReportExporter {

    fun sharedDir(cacheDir: File): File =
        File(cacheDir, ExplorerBatchSummaryFormatter.SHARED_SUBDIR).also { it.mkdirs() }

    fun write(
        cacheDir: File,
        summary: ExplorerBatchSummary,
        localeIsRu: Boolean = true,
        nowMs: Long = System.currentTimeMillis(),
    ): File {
        val body = ExplorerBatchSummaryFormatter.formatRedacted(summary, localeIsRu)
        val dir = sharedDir(cacheDir)
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, ExplorerBatchSummaryFormatter.fileName(nowMs))
        file.writeText(body, Charsets.UTF_8)
        return file
    }
}
