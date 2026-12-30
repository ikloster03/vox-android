package ru.vox.assistant.data.ondevice

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.StatFs
import java.io.File
import java.io.IOException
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
import ru.vox.assistant.R
import ru.vox.assistant.data.models.ModelSizeFormatter
import ru.vox.assistant.i18n.VoxLocale
import ru.vox.core.agent.AgentLocale
import ru.vox.core.debug.VoxDebugLog

sealed class OnDeviceDownloadState {
    data object NotDownloaded : OnDeviceDownloadState()
    data class Downloading(
        val bytesDownloaded: Long,
        val totalBytes: Long?,
        val percent: Int?,
    ) : OnDeviceDownloadState()
    data object Downloaded : OnDeviceDownloadState()
    data class Error(val message: String) : OnDeviceDownloadState()
}

sealed class OnDeviceDownloadStartResult {
    data object Started : OnDeviceDownloadStartResult()
    data object AlreadyDownloaded : OnDeviceDownloadStartResult()
    data object AlreadyInProgress : OnDeviceDownloadStartResult()
    data class Failed(val message: String) : OnDeviceDownloadStartResult()
}

data class OnDeviceStoredModel(
    val id: String,
    val fileName: String,
    val absolutePath: String,
    val bytes: Long,
    val fromCatalog: Boolean,
)

/**
 * Manages on-device LLM files under `filesDir/llm_models/`.
 * Incomplete `.part` downloads are never treated as ready models.
 */
class OnDeviceModelStore(
    private val context: Context,
    private val client: OkHttpClient = OkHttpClient(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    prefsName: String = PREFS_NAME,
    private val modelsRootOverride: File? = null,
    private val hfTokenStore: OnDeviceHfTokenStore = EncryptedOnDeviceHfTokenStore(context),
) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    private val states = MutableStateFlow<Map<String, OnDeviceDownloadState>>(emptyMap())
    private val activeCalls = ConcurrentHashMap<String, Call>()

    val downloadStates: StateFlow<Map<String, OnDeviceDownloadState>> = states.asStateFlow()

    var activeModelId: String?
        get() = prefs.getString(KEY_ACTIVE, null)
        set(value) {
            prefs.edit().putString(KEY_ACTIVE, value).apply()
        }

    var huggingFaceToken: String
        get() = hfTokenStore.token
        set(value) {
            hfTokenStore.token = value
        }

    fun modelsRoot(): File =
        modelsRootOverride?.also { it.mkdirs() }
            ?: File(context.filesDir, MODELS_DIR).also { it.mkdirs() }

    fun modelDir(modelId: String): File =
        File(modelsRoot(), sanitizeId(modelId)).also { it.mkdirs() }

    fun targetFile(modelId: String, fileName: String): File =
        File(modelDir(modelId), fileName)

    fun partFile(modelId: String, fileName: String): File =
        File(modelDir(modelId), "$fileName$PART_SUFFIX")

    fun isReady(modelId: String, fileName: String): Boolean {
        val file = targetFile(modelId, fileName)
        if (!file.isFile || file.length() <= 0L) return false
        if (file.name.endsWith(PART_SUFFIX)) return false
        return true
    }

    fun freeBytes(): Long = runCatching {
        val path = modelsRootOverride?.absolutePath ?: context.filesDir.absolutePath
        val stat = StatFs(path)
        stat.availableBlocksLong * stat.blockSizeLong
    }.getOrDefault(0L)

    fun refreshStates(catalog: List<OnDeviceCatalogModel> = OnDeviceModelCatalog.entries) {
        val next = linkedMapOf<String, OnDeviceDownloadState>()
        catalog.forEach { model ->
            val current = states.value[model.id]
            next[model.id] = when {
                current is OnDeviceDownloadState.Downloading -> current
                isReady(model.id, model.fileName) -> OnDeviceDownloadState.Downloaded
                else -> OnDeviceDownloadState.NotDownloaded
            }
        }
        listImportedModels().forEach { imported ->
            if (imported.id !in next) {
                next[imported.id] = OnDeviceDownloadState.Downloaded
            }
        }
        states.value = next
    }

    fun listDownloadedModels(
        catalog: List<OnDeviceCatalogModel> = OnDeviceModelCatalog.entries,
    ): List<OnDeviceStoredModel> {
        val fromCatalog = catalog.mapNotNull { model ->
            val file = targetFile(model.id, model.fileName)
            if (!isReady(model.id, model.fileName)) return@mapNotNull null
            OnDeviceStoredModel(
                id = model.id,
                fileName = model.fileName,
                absolutePath = file.absolutePath,
                bytes = file.length(),
                fromCatalog = true,
            )
        }
        val imported = listImportedModels().filter { stored ->
            fromCatalog.none { it.id == stored.id }
        }
        return fromCatalog + imported
    }

    fun listImportedModels(): List<OnDeviceStoredModel> {
        val root = modelsRoot()
        if (!root.isDirectory) return emptyList()
        return root.listFiles()
            ?.filter { it.isDirectory }
            ?.mapNotNull { dir ->
                val modelFile = dir.listFiles()
                    ?.firstOrNull { file ->
                        file.isFile &&
                            !file.name.endsWith(PART_SUFFIX) &&
                            OnDeviceModelCatalog.isCompatibleExtension(file.name) &&
                            file.length() > 0L
                    }
                    ?: return@mapNotNull null
                OnDeviceStoredModel(
                    id = dir.name,
                    fileName = modelFile.name,
                    absolutePath = modelFile.absolutePath,
                    bytes = modelFile.length(),
                    fromCatalog = OnDeviceModelCatalog.find(dir.name) != null,
                )
            }
            .orEmpty()
            .sortedBy { it.id }
    }

    fun activeModelPath(): String? {
        val id = activeModelId ?: return null
        val catalog = OnDeviceModelCatalog.find(id)
        if (catalog != null) {
            val file = targetFile(id, catalog.fileName)
            return file.takeIf { isReady(id, catalog.fileName) }?.absolutePath
        }
        return listImportedModels().firstOrNull { it.id == id }?.absolutePath
    }

    fun activeModelFileName(): String? {
        val id = activeModelId ?: return null
        OnDeviceModelCatalog.find(id)?.let { return it.fileName }
        return listImportedModels().firstOrNull { it.id == id }?.fileName
    }

    /** Context / KV-cache limit for the active model (catalog or ekvNNNN in file name). */
    fun activeModelContextLimit(): Int =
        OnDeviceModelCatalog.resolveMaxContextTokens(
            modelId = activeModelId,
            fileName = activeModelFileName(),
            path = activeModelPath(),
        )

    fun downloadedCount(): Int = listDownloadedModels().size

    suspend fun download(
        model: OnDeviceCatalogModel,
        urlOverride: String? = null,
    ): OnDeviceDownloadStartResult {
        if (isReady(model.id, model.fileName)) {
            setState(model.id, OnDeviceDownloadState.Downloaded)
            return OnDeviceDownloadStartResult.AlreadyDownloaded
        }
        if (activeCalls.containsKey(model.id)) {
            return OnDeviceDownloadStartResult.AlreadyInProgress
        }
        val free = freeBytes()
        if (model.approximateBytes > 0L &&
            free > 0L &&
            free < model.approximateBytes + MIN_FREE_BUFFER_BYTES
        ) {
            val msg = "Not enough free space (need ~${ModelSizeFormatter.formatBytes(model.approximateBytes)})"
            setState(model.id, OnDeviceDownloadState.Error(msg))
            return OnDeviceDownloadStartResult.Failed(msg)
        }

        val url = urlOverride?.takeIf { it.isNotBlank() } ?: model.downloadUrl
        setState(
            model.id,
            OnDeviceDownloadState.Downloading(0L, null, null),
        )
        VoxDebugLog.i(TAG, "download start id=${model.id}")

        return withContext(ioDispatcher) {
            val part = partFile(model.id, model.fileName)
            val target = targetFile(model.id, model.fileName)
            val downloader = OnDeviceModelFileDownloader(client)
            var callRef: Call? = null
            val result = downloader.download(
                url = url,
                token = huggingFaceToken,
                part = part,
                target = target,
                isCancelled = { callRef?.isCanceled() == true },
                mapHttpError = { code -> httpErrorMessage(code) },
                onProgress = { progress ->
                    setState(
                        model.id,
                        OnDeviceDownloadState.Downloading(
                            bytesDownloaded = progress.bytesDownloaded,
                            totalBytes = progress.totalBytes,
                            percent = ModelSizeFormatter.percent(
                                progress.bytesDownloaded,
                                progress.totalBytes,
                            ),
                        ),
                    )
                },
                registerCall = { call ->
                    callRef = call
                    activeCalls[model.id] = call
                },
            )
            try {
                if (result.ok) {
                    cleanupPartFiles(model.id)
                    setState(model.id, OnDeviceDownloadState.Downloaded)
                    VoxDebugLog.i(TAG, "download done id=${model.id} bytes=${result.bytesWritten}")
                    OnDeviceDownloadStartResult.Started
                } else {
                    val message = result.message ?: "Download failed"
                    VoxDebugLog.e(TAG, "download fail id=${model.id}: $message")
                    setState(model.id, OnDeviceDownloadState.Error(message))
                    OnDeviceDownloadStartResult.Failed(message)
                }
            } finally {
                callRef?.let { activeCalls.remove(model.id, it) }
            }
        }
    }

    /**
     * Downloads a MediaPipe model from an arbitrary HTTPS URL into a new
     * `custom-…` directory (used by the on-device “+” custom URL flow).
     */
    suspend fun downloadCustomUrl(url: String): OnDeviceDownloadStartResult {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) {
            return OnDeviceDownloadStartResult.Failed("URL is empty")
        }
        val fileName = fileNameFromUrl(trimmed)
        if (!OnDeviceModelCatalog.isCompatibleExtension(fileName)) {
            return OnDeviceDownloadStartResult.Failed(
                "Unsupported model extension (use .task or .bin)",
            )
        }
        val id = "custom-" + sanitizeId(
            fileName.substringBeforeLast('.').ifBlank { "model" },
        ) + "-" + System.currentTimeMillis().toString(36)
        val contextTokens = OnDeviceModelCatalog.parseEkvContextTokens(fileName)
            ?: OnDeviceModelCatalog.DEFAULT_MAX_CONTEXT_TOKENS
        val model = OnDeviceCatalogModel(
            id = id,
            title = fileName,
            descriptionEn = "Custom download",
            descriptionRu = "Своя загрузка",
            fileName = fileName,
            downloadUrl = trimmed,
            approximateBytes = 0L,
            languages = listOf("en", "ru"),
            needsHuggingFaceToken = OnDeviceDownloadHttp.isHuggingFaceUrl(trimmed),
            maxContextTokens = contextTokens,
        )
        return download(model)
    }

    fun cancel(modelId: String) {
        activeCalls[modelId]?.cancel()
    }

    fun select(modelId: String): Boolean {
        val catalog = OnDeviceModelCatalog.find(modelId)
        if (catalog != null) {
            if (!isReady(modelId, catalog.fileName)) return false
            activeModelId = modelId
            return true
        }
        val imported = listImportedModels().firstOrNull { it.id == modelId } ?: return false
        activeModelId = imported.id
        return true
    }

    fun delete(modelId: String): Boolean {
        cancel(modelId)
        val dir = File(modelsRoot(), sanitizeId(modelId))
        val deleted = if (!dir.exists()) true else dir.deleteRecursively()
        if (activeModelId == modelId) {
            activeModelId = null
        }
        setState(modelId, OnDeviceDownloadState.NotDownloaded)
        return deleted
    }

    suspend fun importFromUri(uri: Uri, displayName: String?): OnDeviceStoredModel =
        withContext(ioDispatcher) {
            val name = displayName?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
                ?: "imported-${System.currentTimeMillis()}.task"
            if (!OnDeviceModelCatalog.isCompatibleExtension(name)) {
                throw IOException("Unsupported model extension (use .task or .bin)")
            }
            val id = "import-" + sanitizeId(
                name.substringBeforeLast('.').ifBlank { "model" },
            ) + "-" + System.currentTimeMillis().toString(36)
            val target = targetFile(id, name)
            val part = partFile(id, name)
            part.parentFile?.mkdirs()
            if (part.exists()) part.delete()
            context.contentResolver.openInputStream(uri)?.use { input ->
                part.outputStream().use { output ->
                    input.copyTo(output)
                    output.flush()
                }
            } ?: throw IOException("Cannot open selected file")
            if (part.length() <= 0L) {
                part.delete()
                throw IOException("Selected file is empty")
            }
            if (!part.renameTo(target)) {
                part.copyTo(target, overwrite = true)
                part.delete()
            }
            cleanupPartFiles(id)
            setState(id, OnDeviceDownloadState.Downloaded)
            OnDeviceStoredModel(
                id = id,
                fileName = name,
                absolutePath = target.absolutePath,
                bytes = target.length(),
                fromCatalog = false,
            )
        }

    /** Exposes incomplete part paths for tests / diagnostics. */
    fun listPartFiles(): List<File> {
        val root = modelsRoot()
        if (!root.exists()) return emptyList()
        return root.walkTopDown()
            .filter { it.isFile && it.name.endsWith(PART_SUFFIX) }
            .toList()
    }

    private fun httpErrorMessage(code: Int): String {
        val isRu = VoxLocale.agentLocale(context) == AgentLocale.RU
        val mapped = OnDeviceDownloadHttp.httpErrorMessage(code, isRu)
        // Prefer string resources when available (parity with values / values-ru).
        return when (code) {
            401, 403 -> runCatching {
                context.getString(R.string.on_device_llm_error_hf_auth, code)
            }.getOrDefault(mapped)
            else -> runCatching {
                context.getString(R.string.on_device_llm_error_http, code)
            }.getOrDefault(mapped)
        }
    }

    private fun cleanupPartFiles(modelId: String) {
        val dir = File(modelsRoot(), sanitizeId(modelId))
        dir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(PART_SUFFIX) }
            ?.forEach { runCatching { it.delete() } }
    }

    private fun setState(modelId: String, state: OnDeviceDownloadState) {
        states.update { current -> current + (modelId to state) }
    }

    companion object {
        private const val TAG = "OnDeviceModels"
        const val MODELS_DIR = "llm_models"
        const val PART_SUFFIX = ".part"
        const val PREFS_NAME = "vox_on_device_llm"
        private const val KEY_ACTIVE = "active_model_id"
        private const val MIN_FREE_BUFFER_BYTES = 64L * 1024L * 1024L

        fun sanitizeId(raw: String): String =
            raw.trim()
                .lowercase()
                .replace(Regex("[^a-z0-9._-]"), "-")
                .trim('-')
                .ifBlank { "model" }

        fun fileNameFromUrl(url: String): String {
            val path = url.substringBefore('#').substringBefore('?')
            val last = path.substringAfterLast('/').trim()
            return last.ifBlank { "model.task" }
        }
    }
}
