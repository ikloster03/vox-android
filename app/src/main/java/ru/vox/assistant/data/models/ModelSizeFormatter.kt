package ru.vox.assistant.data.models

import java.util.Locale
import kotlin.math.roundToInt

object ModelSizeFormatter {

    fun formatBytes(bytes: Long): String {
        if (bytes < 0L) return "—"
        if (bytes < 1024L) return "$bytes Б"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.0f КБ", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) {
            val pattern = if (mb >= 100.0) "%.0f МБ" else "%.1f МБ"
            return String.format(Locale.US, pattern, mb)
        }
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.1f ГБ", gb)
    }

    fun percent(downloaded: Long, total: Long?): Int? {
        if (total == null || total <= 0L) return null
        val raw = (downloaded.toDouble() / total.toDouble()) * 100.0
        return raw.roundToInt().coerceIn(0, 100)
    }
}
