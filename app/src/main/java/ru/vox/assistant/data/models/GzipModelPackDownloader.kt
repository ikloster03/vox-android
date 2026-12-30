package ru.vox.assistant.data.models

import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import ru.vox.assistant.data.models.ModelDownloadErrorKind as Reason

/**
 * One install attempt of a gzip model pack. Every file is downloaded, verified by size and
 * SHA-256 and unpacked into a `.part` file; the final files appear only once all succeeded.
 */
internal class GzipModelPackDownloader(
    private val client: OkHttpClient,
    private val storage: ModelStorage,
    private val modelId: String,
    private val pack: List<GzipModelFile>,
) {
    class Failure(val reason: Reason, message: String) : IOException(message)

    private val lock = Any()
    private var cancelled = false
    private var call: Call? = null

    val totalBytes: Long = pack.sumOf { it.downloadBytes }

    val isCancelled: Boolean
        get() = synchronized(lock) { cancelled }

    fun cancel() {
        synchronized(lock) {
            cancelled = true
            call?.cancel()
        }
    }

    /** Blocks until installed; on any failure no file of the pack remains. */
    fun install(onProgress: (Long) -> Unit) {
        val staged = mutableListOf<File>()
        try {
            var done = 0L
            for (file in pack) {
                val compressed = storage.partFile(modelId, "${file.fileName}.gz")
                val unpacked = storage.partFile(modelId, file.fileName)
                staged += compressed
                staged += unpacked
                download(file, compressed) { onProgress(done + it) }
                unpack(file, compressed, unpacked)
                compressed.delete()
                done += file.downloadBytes
            }
            synchronized(lock) {
                if (cancelled) throw Failure(Reason.CANCELLED, "cancelled")
                try {
                    for (file in pack) {
                        val target = storage.targetFile(modelId, file.fileName)
                        target.delete()
                        if (!storage.partFile(modelId, file.fileName).renameTo(target)) {
                            throw Failure(Reason.STORAGE, "Cannot save ${file.fileName}")
                        }
                    }
                } catch (e: Failure) {
                    pack.forEach { storage.targetFile(modelId, it.fileName).delete() }
                    throw e
                }
            }
        } finally {
            staged.forEach { it.delete() }
        }
    }

    private fun download(file: GzipModelFile, to: File, onProgress: (Long) -> Unit) {
        val next = client.newCall(Request.Builder().url(file.url).build())
        synchronized(lock) {
            if (cancelled) throw Failure(Reason.CANCELLED, "cancelled")
            call = next
        }
        next.execute().use { response ->
            if (!response.isSuccessful) throw Failure(Reason.HTTP, "HTTP ${response.code}")
            val body = response.body ?: throw Failure(Reason.HTTP, "Empty response")
            val digest = MessageDigest.getInstance("SHA-256")
            var received = 0L
            var reportedPercent = -1
            body.byteStream().use { input ->
                to.outputStream().use { output ->
                    val buffer = ByteArray(BUFFER)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        received += read
                        if (received > file.downloadBytes) {
                            throw Failure(Reason.INTEGRITY, "File too large: ${file.fileName}")
                        }
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        val percent = ModelSizeFormatter.percent(received, file.downloadBytes) ?: 0
                        if (percent != reportedPercent) {
                            reportedPercent = percent
                            onProgress(received)
                        }
                    }
                }
            }
            checkCancelled()
            if (received != file.downloadBytes) {
                throw Failure(Reason.INTEGRITY, "Size $received != ${file.downloadBytes}: ${file.fileName}")
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (!actual.equals(file.sha256, ignoreCase = true)) {
                throw Failure(Reason.INTEGRITY, "SHA-256 mismatch: ${file.fileName}")
            }
        }
    }

    private fun unpack(file: GzipModelFile, from: File, to: File) {
        var written = 0L
        GZIPInputStream(from.inputStream(), BUFFER).use { input ->
            to.outputStream().use { output ->
                val buffer = ByteArray(BUFFER)
                while (true) {
                    checkCancelled()
                    val read = input.read(buffer)
                    if (read < 0) break
                    written += read
                    if (written > file.unpackedBytes) {
                        throw Failure(Reason.INTEGRITY, "Unpacked file too large: ${file.fileName}")
                    }
                    output.write(buffer, 0, read)
                }
            }
        }
        if (written != file.unpackedBytes) {
            throw Failure(Reason.INTEGRITY, "Unpacked size $written: ${file.fileName}")
        }
    }

    private fun checkCancelled() {
        if (isCancelled) throw Failure(Reason.CANCELLED, "cancelled")
    }

    private companion object {
        const val BUFFER = 64 * 1024
    }
}
