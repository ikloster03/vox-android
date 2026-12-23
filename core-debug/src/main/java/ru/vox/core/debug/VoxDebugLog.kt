package ru.vox.core.debug

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Thread-safe in-memory ring-buffer logger for on-device diagnostics.
 * Never stores secrets: messages are redacted before insertion.
 */
object VoxDebugLog {
    const val DEFAULT_CAPACITY = 500
    /** Newest entries kept in a shareable diagnostics paste (chat-friendly). */
    const val EXPORT_MAX_ENTRIES = 150
    /** Soft char cap for exported log lines (header note excluded). */
    const val EXPORT_MAX_CHARS = 12_000

    enum class Level { D, I, W, E }

    data class Entry(
        val timestampMs: Long,
        val level: Level,
        val tag: String,
        val message: String,
    ) {
        fun formatLine(timeFormat: SimpleDateFormat = defaultTimeFormat()): String {
            val time = synchronized(timeFormat) { timeFormat.format(Date(timestampMs)) }
            return "$time ${level.name}/$tag: $message"
        }
    }

    @Volatile
    private var capacity: Int = DEFAULT_CAPACITY
    private val entries = CopyOnWriteArrayList<Entry>()

    fun clear() {
        entries.clear()
    }

    fun size(): Int = entries.size

    fun snapshot(): List<Entry> = entries.toList()

    fun setCapacity(maxEntries: Int) {
        require(maxEntries > 0) { "capacity must be > 0" }
        capacity = maxEntries
        trimToCapacity()
    }

    fun d(tag: String, message: String) = log(Level.D, tag, message)
    fun i(tag: String, message: String) = log(Level.I, tag, message)
    fun w(tag: String, message: String) = log(Level.W, tag, message)
    fun e(tag: String, message: String) = log(Level.E, tag, message)

    fun log(level: Level, tag: String, message: String) {
        val safe = SecretRedactor.redact(message)
        entries.add(
            Entry(
                timestampMs = System.currentTimeMillis(),
                level = level,
                tag = tag,
                message = safe,
            ),
        )
        trimToCapacity()
    }

    fun formatLines(): String =
        snapshot().joinToString(separator = "\n") { it.formatLine() }

    /**
     * Tail-first export for diagnostics share/copy: keeps the newest entries so
     * pasting into chat does not truncate the incident that just happened.
     */
    fun formatLinesForExport(
        maxEntries: Int = EXPORT_MAX_ENTRIES,
        maxChars: Int = EXPORT_MAX_CHARS,
    ): String {
        require(maxEntries > 0) { "maxEntries must be > 0" }
        require(maxChars > 0) { "maxChars must be > 0" }
        val all = snapshot()
        if (all.isEmpty()) return ""
        var slice = all.takeLast(maxEntries.coerceAtMost(all.size))
        var omitted = all.size - slice.size
        var text = slice.joinToString(separator = "\n") { it.formatLine() }
        while (text.length > maxChars && slice.size > 1) {
            slice = slice.drop(1)
            omitted += 1
            text = slice.joinToString(separator = "\n") { it.formatLine() }
        }
        if (omitted <= 0) return text
        return buildString {
            appendLine(
                "(omitted $omitted older log line(s); showing newest ${slice.size})",
            )
            append(text)
        }
    }

    private fun trimToCapacity() {
        val max = capacity
        while (entries.size > max) {
            if (entries.isEmpty()) break
            runCatching { entries.removeAt(0) }
        }
    }

    internal fun defaultTimeFormat(): SimpleDateFormat =
        SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
}
