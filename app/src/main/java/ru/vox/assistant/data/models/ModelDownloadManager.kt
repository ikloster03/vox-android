package ru.vox.assistant.data.models

import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import ru.vox.core.debug.VoxDebugLog

sealed class ModelDownloadState {
    data object NotDownloaded : ModelDownloadState()
    data class Downloading(
        val bytesDownloaded: Long,
        val totalBytes: Long?,
        val percent: Int?,
    ) : ModelDownloadState()
    data object Downloaded : ModelDownloadState()
    data class Error(val message: String) : ModelDownloadState()
}

sealed class DownloadStartResult {
    data object Started : DownloadStartResult()
    data object AlreadyDownloaded : DownloadStartResult()
    data object AlreadyInProgress : DownloadStartResult()
    data object BlockedByWifiGuard : DownloadStartResult()
    data class Failed(val message: String) : DownloadStartResult()
}

/**
 * Streams model files via OkHttp into `filesDir/models/<id>/` with atomic `.part` rename,
 * optional gzip decompress, companion files, cancellation, progress, SHA-256, and Wi-Fi guard.
 */
class ModelDownloadManager(
    private val storage: ModelStorage,
    private val preferences: ModelPrefs,
    private val networkGuard: NetworkGuard,
    private val client: OkHttpClient = OkHttpClient(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val states = MutableStateFlow<Map<String, ModelDownloadState>>(emptyMap())
    private val activeCalls = ConcurrentHashMap<String, Call>()
    private val cancelFlags = ConcurrentHashMap<String, AtomicBoolean>()

    val downloadStates: StateFlow<Map<String, ModelDownloadState>> = states.asStateFlow()

    fun refreshStates(catalog: List<CatalogModel> = ModelCatalog.entries) {
        val next = catalog.associate { model ->
            model.id to when (val source = model.source) {
                is ModelSource.Builtin -> ModelDownloadState.Downloaded
                is ModelSource.Downloadable -> {
                    val current = states.value[model.id]
                    if (current is ModelDownloadState.Downloading) {
                        current
                    } else if (isPackDownloaded(model.id, source)) {
                        ModelDownloadState.Downloaded
                    } else {
                        ModelDownloadState.NotDownloaded
                    }
                }
            }
        }
        states.value = next
    }

    fun stateFor(modelId: String): ModelDownloadState =
        states.value[modelId] ?: ModelDownloadState.NotDownloaded

    fun canStartDownload(): Boolean {
        if (!preferences.wifiOnly) return true
        return !networkGuard.isActiveNetworkMetered()
    }

    fun isPackDownloaded(modelId: String, source: ModelSource.Downloadable): Boolean {
        if (!storage.isDownloaded(modelId, source.fileName)) return false
        return source.companions.all { storage.isDownloaded(modelId, it.fileName) }
    }

    suspend fun download(model: CatalogModel, urlOverride: String? = null): DownloadStartResult {
        val source = model.source
        if (source !is ModelSource.Downloadable) {
            return DownloadStartResult.Failed("Модель встроена и не требует загрузки")
        }
        if (isPackDownloaded(model.id, source)) {
            setState(model.id, ModelDownloadState.Downloaded)
            return DownloadStartResult.AlreadyDownloaded
        }
        if (cancelFlags.containsKey(model.id) || activeCalls.containsKey(model.id)) {
            return DownloadStartResult.AlreadyInProgress
        }
        if (!canStartDownload()) {
            return DownloadStartResult.BlockedByWifiGuard
        }

        val url = urlOverride?.takeIf { it.isNotBlank() }
            ?: preferences.resolveUrl(model)
            ?: source.defaultUrl

        val cancelFlag = AtomicBoolean(false)
        cancelFlags[model.id] = cancelFlag

        setState(
            model.id,
            ModelDownloadState.Downloading(bytesDownloaded = 0L, totalBytes = null, percent = null),
        )
        VoxDebugLog.i(TAG, "download start id=${model.id}")

        return withContext(ioDispatcher) {
            try {
                downloadOne(
                    modelId = model.id,
                    url = url,
                    finalFileName = source.fileName,
                    remoteFileName = source.remoteFileName(),
                    sha256 = source.sha256,
                    expectedBytes = source.expectedDownloadBytes,
                    decompressGzip = source.decompressGzip,
                    progressBase = 0L,
                    progressTotalHint = source.expectedDownloadBytes?.let { main ->
                        main + source.companions.sumOf { it.expectedDownloadBytes ?: 0L }
                    },
                    cancelFlag = cancelFlag,
                )

                var base = source.expectedDownloadBytes ?: 0L
                for (companion in source.companions) {
                    downloadOne(
                        modelId = model.id,
                        url = companion.url,
                        finalFileName = companion.fileName,
                        remoteFileName = companion.remoteFileName(),
                        sha256 = companion.sha256,
                        expectedBytes = companion.expectedDownloadBytes,
                        decompressGzip = companion.decompressGzip,
                        progressBase = base,
                        progressTotalHint = source.expectedDownloadBytes?.let { main ->
                            main + source.companions.sumOf { it.expectedDownloadBytes ?: 0L }
                        },
                        cancelFlag = cancelFlag,
                    )
                    base += companion.expectedDownloadBytes ?: 0L
                }

                if (!isPackDownloaded(model.id, source)) {
                    throw IOException("Не удалось сохранить файлы модели")
                }
                setState(model.id, ModelDownloadState.Downloaded)
                VoxDebugLog.i(TAG, "download done id=${model.id}")
                DownloadStartResult.Started
            } catch (t: Throwable) {
                val message = when {
                    cancelFlag.get() || t.message == CANCELLED_MESSAGE -> "Загрузка отменена"
                    else -> t.message ?: "Ошибка загрузки"
                }
                VoxDebugLog.e(TAG, "download fail id=${model.id}: $message")
                setState(model.id, ModelDownloadState.Error(message))
                DownloadStartResult.Failed(message)
            } finally {
                activeCalls.remove(model.id)
                cancelFlags.remove(model.id, cancelFlag)
            }
        }
    }

    private fun downloadOne(
        modelId: String,
        url: String,
        finalFileName: String,
        remoteFileName: String,
        sha256: String?,
        expectedBytes: Long?,
        decompressGzip: Boolean,
        progressBase: Long,
        progressTotalHint: Long?,
        cancelFlag: AtomicBoolean,
    ) {
        if (storage.isDownloaded(modelId, finalFileName)) {
            return
        }
        val part = storage.partFile(modelId, remoteFileName)
        val gzOrRawTarget = storage.targetFile(modelId, remoteFileName)
        val finalTarget = storage.targetFile(modelId, finalFileName)
        part.parentFile?.mkdirs()
        if (part.exists()) part.delete()

        val request = Request.Builder().url(url).get().build()
        val call = client.newCall(request)
        activeCalls[modelId] = call

        try {
            if (cancelFlag.get()) throw IOException(CANCELLED_MESSAGE)
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("HTTP ${response.code}")
                }
                val body = response.body ?: throw IOException("Пустой ответ сервера")
                val total = body.contentLength().takeIf { it > 0L } ?: expectedBytes
                val digest = sha256?.let { MessageDigest.getInstance("SHA-256") }
                var downloaded = 0L

                body.byteStream().use { input ->
                    part.outputStream().use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER)
                        while (true) {
                            if (cancelFlag.get() || call.isCanceled()) {
                                throw IOException(CANCELLED_MESSAGE)
                            }
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            digest?.update(buffer, 0, read)
                            downloaded += read
                            val overall = progressBase + downloaded
                            setState(
                                modelId,
                                ModelDownloadState.Downloading(
                                    bytesDownloaded = overall,
                                    totalBytes = progressTotalHint ?: total?.let { progressBase + it },
                                    percent = ModelSizeFormatter.percent(
                                        overall,
                                        progressTotalHint ?: total?.let { progressBase + it },
                                    ),
                                ),
                            )
                        }
                        output.flush()
                    }
                }

                sha256?.let { expected ->
                    val actual = digest!!.digest().joinToString("") { b -> "%02x".format(b) }
                    if (!actual.equals(expected, ignoreCase = true)) {
                        part.delete()
                        throw IOException("Контрольная сумма SHA-256 не совпала")
                    }
                }

                if (expectedBytes != null && part.length() != expectedBytes) {
                    VoxDebugLog.w(
                        TAG,
                        "size differs id=$modelId file=$remoteFileName " +
                            "expected=$expectedBytes actual=${part.length()}",
                    )
                }

                if (!part.renameTo(gzOrRawTarget)) {
                    part.copyTo(gzOrRawTarget, overwrite = true)
                    part.delete()
                }
                if (!gzOrRawTarget.isFile || gzOrRawTarget.length() <= 0L) {
                    throw IOException("Не удалось сохранить файл модели")
                }

                if (decompressGzip) {
                    gunzipTo(gzOrRawTarget, finalTarget)
                    if (gzOrRawTarget.absolutePath != finalTarget.absolutePath) {
                        gzOrRawTarget.delete()
                    }
                    if (!finalTarget.isFile || finalTarget.length() <= 0L) {
                        throw IOException("Не удалось распаковать gzip модели")
                    }
                } else if (gzOrRawTarget.absolutePath != finalTarget.absolutePath) {
                    if (!gzOrRawTarget.renameTo(finalTarget)) {
                        gzOrRawTarget.copyTo(finalTarget, overwrite = true)
                        gzOrRawTarget.delete()
                    }
                }
            }
        } catch (t: Throwable) {
            cleanupPartial(part)
            runCatching {
                if (gzOrRawTarget.exists() && !storage.isDownloaded(modelId, finalFileName)) {
                    gzOrRawTarget.delete()
                }
            }
            if (cancelFlag.get() || call.isCanceled() || t.message == CANCELLED_MESSAGE) {
                throw IOException(CANCELLED_MESSAGE)
            }
            throw t
        }
    }

    private fun gunzipTo(gz: File, out: File) {
        val part = File(out.parentFile, out.name + FileModelStorage.PART_SUFFIX)
        if (part.exists()) part.delete()
        GZIPInputStream(gz.inputStream().buffered()).use { input ->
            part.outputStream().buffered().use { output ->
                input.copyTo(output)
                output.flush()
            }
        }
        if (out.exists()) out.delete()
        if (!part.renameTo(out)) {
            part.copyTo(out, overwrite = true)
            part.delete()
        }
    }

    fun cancel(modelId: String) {
        cancelFlags[modelId]?.set(true)
        activeCalls[modelId]?.cancel()
    }

    fun delete(model: CatalogModel): Boolean {
        cancel(model.id)
        val source = model.source
        if (source is ModelSource.Builtin) return false
        if (model.id == ModelCatalog.TINYASR_EN_RU_UK_ID) {
            runCatching { ru.vox.core.audio.tinyasr.TinyAsrModelHolder.release() }
        }
        val deleted = storage.deleteModel(model.id)
        setState(model.id, ModelDownloadState.NotDownloaded)
        if (preferences.activeSttModelId == model.id) {
            preferences.activeSttModelId = ModelCatalog.SYSTEM_STT_ID
        }
        if (preferences.activeLlmModelId == model.id) {
            preferences.activeLlmModelId = null
        }
        return deleted
    }

    /**
     * @return false when the model cannot be activated (e.g. on-device STT without runtime).
     */
    fun select(model: CatalogModel): Boolean {
        when (model.group) {
            ModelGroup.STT -> {
                if (!SttEngineResolver.isSelectableAsActiveStt(model.id, storage)) {
                    VoxDebugLog.w(
                        TAG,
                        "refuse select STT '${model.id}' — runtime/model not ready; " +
                            "keeping ${ModelCatalog.SYSTEM_STT_ID}",
                    )
                    preferences.activeSttModelId = ModelCatalog.SYSTEM_STT_ID
                    return false
                }
                preferences.activeSttModelId = model.id
                return true
            }
            ModelGroup.LLM -> {
                require(model.source is ModelSource.Downloadable)
                require(storage.isDownloaded(model.id, model.source.fileName))
                preferences.activeLlmModelId = model.id
                return true
            }
        }
    }

    private fun cleanupPartial(part: File) {
        runCatching { if (part.exists()) part.delete() }
    }

    private fun setState(modelId: String, state: ModelDownloadState) {
        states.update { current -> current + (modelId to state) }
    }

    companion object {
        private const val TAG = "Models"
        private const val DEFAULT_BUFFER = 64 * 1024
        private const val CANCELLED_MESSAGE = "cancelled"
    }
}
