package ru.vox.assistant.data.ondevice

import java.io.File
import java.io.IOException
import okhttp3.Call
import okhttp3.OkHttpClient

/**
 * Streams a model file via OkHttp into a `.part` path, then atomically renames to [target].
 * Auth header scoping is delegated to [OnDeviceDownloadHttp].
 */
class OnDeviceModelFileDownloader(
    private val client: OkHttpClient = OkHttpClient(),
) {
    data class Progress(
        val bytesDownloaded: Long,
        val totalBytes: Long?,
    )

    data class Result(
        val ok: Boolean,
        val message: String? = null,
        val bytesWritten: Long = 0L,
        val call: Call? = null,
    )

    fun download(
        url: String,
        token: String,
        part: File,
        target: File,
        isCancelled: () -> Boolean = { false },
        mapHttpError: (Int) -> String = { code ->
            OnDeviceDownloadHttp.httpErrorMessage(code, isRu = false)
        },
        onProgress: (Progress) -> Unit = {},
        registerCall: (Call) -> Unit = {},
    ): Result {
        part.parentFile?.mkdirs()
        if (part.exists()) part.delete()
        if (target.exists()) target.delete()

        val request = OnDeviceDownloadHttp.buildGetRequest(url, token)
        val call = client.newCall(request)
        registerCall(call)
        return try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    return Result(ok = false, message = mapHttpError(response.code), call = call)
                }
                val body = response.body ?: return Result(
                    ok = false,
                    message = "Empty response",
                    call = call,
                )
                val total = body.contentLength().takeIf { it > 0L }
                var downloaded = 0L
                body.byteStream().use { input ->
                    part.outputStream().use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER)
                        while (true) {
                            if (isCancelled() || call.isCanceled()) {
                                throw IOException(CANCELLED_MESSAGE)
                            }
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            onProgress(Progress(downloaded, total))
                        }
                        output.flush()
                    }
                }
                if (!part.renameTo(target)) {
                    part.copyTo(target, overwrite = true)
                    part.delete()
                }
                if (!target.isFile || target.length() <= 0L) {
                    return Result(ok = false, message = "Failed to save model file", call = call)
                }
                Result(ok = true, bytesWritten = target.length(), call = call)
            }
        } catch (t: Throwable) {
            runCatching { if (part.exists()) part.delete() }
            val message = when {
                call.isCanceled() || t.message == CANCELLED_MESSAGE -> "Download cancelled"
                else -> t.message ?: "Download failed"
            }
            Result(ok = false, message = message, call = call)
        }
    }

    companion object {
        private const val DEFAULT_BUFFER = 64 * 1024
        private const val CANCELLED_MESSAGE = "cancelled"
    }
}
