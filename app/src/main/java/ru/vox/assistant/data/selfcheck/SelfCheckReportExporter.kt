package ru.vox.assistant.data.selfcheck

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import ru.vox.core.debug.SelfCheckItem
import ru.vox.core.debug.SelfCheckReportFormatter
import ru.vox.core.debug.SelfCheckReportHeader
import ru.vox.core.debug.SelfCheckRedactor

/**
 * Writes anonymized Self-Check reports into cache for FileProvider sharing.
 */
object SelfCheckReportExporter {
    const val SHARED_SUBDIR = "shared_self_check"

    fun sharedDir(cacheDir: File): File =
        File(cacheDir, SHARED_SUBDIR).also { it.mkdirs() }

    fun timestampCompact(nowMs: Long = System.currentTimeMillis()): String {
        val fmt = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
        fmt.timeZone = TimeZone.getDefault()
        return fmt.format(Date(nowMs))
    }

    fun timestampIso(nowMs: Long = System.currentTimeMillis()): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US)
        fmt.timeZone = TimeZone.getDefault()
        return fmt.format(Date(nowMs))
    }

    fun write(
        cacheDir: File,
        header: SelfCheckReportHeader,
        items: List<SelfCheckItem>,
        logTail: String,
        lastCrashSection: String?,
        nowMs: Long = System.currentTimeMillis(),
    ): File {
        val body = SelfCheckReportFormatter.format(
            header = header,
            items = items,
            logTail = SelfCheckRedactor.redact(logTail),
            lastCrashSection = lastCrashSection?.let { SelfCheckRedactor.redact(it) },
        )
        val file = File(sharedDir(cacheDir), SelfCheckReportFormatter.fileName(timestampCompact(nowMs)))
        file.writeText(SelfCheckRedactor.redact(body), Charsets.UTF_8)
        return file
    }
}
