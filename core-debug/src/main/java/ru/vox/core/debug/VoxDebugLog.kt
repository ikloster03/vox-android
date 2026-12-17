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
