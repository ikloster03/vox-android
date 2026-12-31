package ru.vox.core.debug

import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference

/**
 * Persists the latest uncaught exception so diagnostics survive process death.
 * Install once from [android.app.Application.onCreate] via [installHandler].
 */
object LastCrashStore {
    const val FILE_NAME = "last_crash.txt"
    private const val SECTION_HEADER = "--- Last crash ---"
    private const val MAX_CHARS = 24_000

    private val fileRef = AtomicReference<File?>(null)

    fun init(filesDir: File) {
        fileRef.set(File(filesDir, FILE_NAME))
    }

    /**
     * Chains a recorder in front of the previous default handler.
     * Safe to call once; subsequent calls are no-ops if already installed for this process.
     */
    @JvmStatic
    fun installHandler(filesDir: File) {
        init(filesDir)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        if (previous is RecordingHandler) return
        Thread.setDefaultUncaughtExceptionHandler(RecordingHandler(previous))
    }

    fun record(thread: Thread, error: Throwable) {
        val target = fileRef.get() ?: return
        runCatching {
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS Z", Locale.US).format(Date())
            val sw = StringWriter()
            error.printStackTrace(PrintWriter(sw))
            val body = buildString {
                appendLine("time=$stamp")
                appendLine("thread=${thread.name}")
                appendLine("exception=${error.javaClass.name}: ${error.message}")
                appendLine("stacktrace:")
                append(sw.toString())
            }.take(MAX_CHARS)
            target.parentFile?.mkdirs()
            target.writeText(body)
        }.onFailure {
            // Last resort — never throw from a crash handler.
        }
    }

    fun readRaw(): String? {
        val target = fileRef.get() ?: return null
        if (!target.exists()) return null
        return runCatching { target.readText() }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    fun formatSection(): String? {
        val raw = readRaw() ?: return null
        return buildString {
            appendLine(SECTION_HEADER)
            append(raw)
            if (!raw.endsWith("\n")) appendLine()
        }
    }

    fun clear() {
        val target = fileRef.get() ?: return
        runCatching { if (target.exists()) target.delete() }
    }

    private class RecordingHandler(
        private val previous: Thread.UncaughtExceptionHandler?,
    ) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(thread: Thread, error: Throwable) {
            record(thread, error)
            previous?.uncaughtException(thread, error)
        }
    }
}
