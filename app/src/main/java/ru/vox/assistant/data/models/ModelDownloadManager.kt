package ru.vox.assistant.data.models

import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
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
 * cancellation, progress, optional SHA-256 verification, and Wi-Fi-only guard.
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

    val downloadStates: StateFlow<Map<String, ModelDownloadState>> = states.asStateFlow()

    fun refreshStates(catalog: List<CatalogModel> = ModelCatalog.entries) {
        val next = catalog.associate { model ->
            model.id to when (val source = model.source) {
                is ModelSource.Builtin -> ModelDownloadState.Downloaded
                is ModelSource.Downloadable -> {
                    val current = states.value[model.id]
                    if (current is ModelDownloadState.Downloading) {
                        current
                    } else if (storage.isDownloaded(model.id, source.fileName)) {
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

    suspend fun download(model: CatalogModel, urlOverride: String? = null): DownloadStartResult {
        val source = model.source
        if (source !is ModelSource.Downloadable) {
            return DownloadStartResult.Failed("Модель встроена и не требует загрузки")
        }
        if (storage.isDownloaded(model.id, source.fileName)) {
            setState(model.id, ModelDownloadState.Downloaded)
            return DownloadStartResult.AlreadyDownloaded
        }
        if (activeCalls.containsKey(model.id)) {
            return DownloadStartResult.AlreadyInProgress
        }
        if (!canStartDownload()) {
            return DownloadStartResult.BlockedByWifiGuard
        }

        val url = urlOverride?.takeIf { it.isNotBlank() }
            ?: preferences.resolveUrl(model)
            ?: source.defaultUrl

        setState(
            model.id,
            ModelDownloadState.Downloading(bytesDownloaded = 0L, totalBytes = null, percent = null),
        )
        VoxDebugLog.i(TAG, "download start id=${model.id}")

        return withContext(ioDispatcher) {
            val part = storage.partFile(model.id, source.fileName)
            val target = storage.targetFile(model.id, source.fileName)
            part.parentFile?.mkdirs()
            if (part.exists()) part.delete()
            if (target.exists()) target.delete()

            val request = Request.Builder().url(url).get().build()
            val call = client.newCall(request)
            activeCalls[model.id] = call

            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IOException("HTTP ${response.code}")
                    }
                    val body = response.body ?: throw IOException("Пустой ответ сервера")
                    val total = body.contentLength().takeIf { it > 0L }
                    val digest = source.sha256?.let { MessageDigest.getInstance("SHA-256") }
                    var downloaded = 0L

                    body.byteStream().use { input ->
                        part.outputStream().use { output ->
                            val buffer = ByteArray(DEFAULT_BUFFER)
                            while (true) {
                                if (call.isCanceled()) {
                                    throw IOException(CANCELLED_MESSAGE)
                                }
                                val read = input.read(buffer)
                                if (read < 0) break
                                output.write(buffer, 0, read)
                                digest?.update(buffer, 0, read)
                                downloaded += read
                                setState(
                                    model.id,
                                    ModelDownloadState.Downloading(
                                        bytesDownloaded = downloaded,
                                        totalBytes = total,
                                        percent = ModelSizeFormatter.percent(downloaded, total),
                                    ),
                                )
                            }
                            output.flush()
                        }
                    }

                    source.sha256?.let { expected ->
                        val actual = digest!!.digest().joinToString("") { b -> "%02x".format(b) }
                        if (!actual.equals(expected, ignoreCase = true)) {
                            part.delete()
                            throw IOException("Контрольная сумма SHA-256 не совпала")
                        }
                    }

                    if (!part.renameTo(target)) {
                        // Cross-filesystem fallback
                        part.copyTo(target, overwrite = true)
                        part.delete()
                    }
                    if (!target.isFile || target.length() <= 0L) {
                        throw IOException("Не удалось сохранить файл модели")
                    }
                    setState(model.id, ModelDownloadState.Downloaded)
                    VoxDebugLog.i(TAG, "download done id=${model.id} bytes=${target.length()}")
                    DownloadStartResult.Started
                }
            } catch (t: Throwable) {
                cleanupPartial(part)
                val message = when {
                    call.isCanceled() || t.message == CANCELLED_MESSAGE -> "Загрузка отменена"
                    else -> t.message ?: "Ошибка загрузки"
                }
                VoxDebugLog.e(TAG, "download fail id=${model.id}: $message")
                setState(model.id, ModelDownloadState.Error(message))
                if (call.isCanceled() || t.message == CANCELLED_MESSAGE) {
                    DownloadStartResult.Failed(message)
                } else {
                    DownloadStartResult.Failed(message)
                }
            } finally {
                activeCalls.remove(model.id, call)
            }
        }
    }

    fun cancel(modelId: String) {
        activeCalls[modelId]?.cancel()
    }

    fun delete(model: CatalogModel): Boolean {
        cancel(model.id)
        val source = model.source
        if (source is ModelSource.Builtin) return false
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
                if (!SttEngineResolver.isSelectableAsActiveStt(model.id)) {
                    VoxDebugLog.w(
                        TAG,
                        "refuse select STT '${model.id}' — native runtime not ready; " +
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
