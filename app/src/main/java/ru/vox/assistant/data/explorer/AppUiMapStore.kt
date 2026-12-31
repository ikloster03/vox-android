package ru.vox.assistant.data.explorer

import android.content.Context
import java.io.File
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ru.vox.core.data.storage.StorageDispatchers
import ru.vox.core.data.storage.StorageLoadState
import ru.vox.core.debug.VoxDebugLog

/**
 * Persistent App Explorer UI maps (JSON under filesDir).
 * Thread-safe; keyed by [AppUiMap.packageName].
 */
class AppUiMapStore(
    private val file: File,
    private val storageDispatchers: StorageDispatchers = StorageDispatchers(),
) {
    constructor(
        context: Context,
        storageDispatchers: StorageDispatchers = StorageDispatchers(),
    ) : this(File(context.filesDir, FILE_NAME), storageDispatchers)

    private val lock = ReentrantLock()
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    private val _loadState = MutableStateFlow<StorageLoadState>(StorageLoadState.Loading)
    val loadState: StateFlow<StorageLoadState> = _loadState.asStateFlow()

    private val _maps = MutableStateFlow<List<AppUiMap>>(emptyList())
    val maps: StateFlow<List<AppUiMap>> = _maps.asStateFlow()

    suspend fun load() {
        _loadState.value = StorageLoadState.Loading
        try {
            storageDispatchers.onIo {
                lock.withLock { _maps.value = loadFromDisk() }
            }
            _loadState.value = StorageLoadState.Ready
        } catch (t: Throwable) {
            _loadState.value = StorageLoadState.Failed(t.javaClass.simpleName, recoverable = true)
        }
    }

    private fun ensureBootstrappedLocked() {
        if (_loadState.value is StorageLoadState.Ready) return
        try {
            _maps.value = loadFromDisk()
            _loadState.value = StorageLoadState.Ready
        } catch (t: Throwable) {
            _loadState.value = StorageLoadState.Failed(t.javaClass.simpleName, recoverable = true)
        }
    }

    private suspend fun <T> onDiskAsync(block: () -> T): T = storageDispatchers.onIo {
        lock.withLock {
            ensureBootstrappedLocked()
            block()
        }
    }

    /**
     * Temporary bridge for explorer batch workers already on [Dispatchers.IO]
     * (nested withContext(IO) can starve the pool). Not for Main UI.
     */
    private fun <T> onDiskBlocking(block: () -> T): T = storageDispatchers.blockingIo {
        lock.withLock {
            ensureBootstrappedLocked()
            block()
        }
    }

    fun list(): List<AppUiMap> = _maps.value

    fun findByPackage(packageName: String): AppUiMap? {
        val key = packageName.trim().lowercase()
        if (key.isEmpty()) return null
        return _maps.value.firstOrNull { it.packageName.equals(key, ignoreCase = true) }
    }

    suspend fun upsert(map: AppUiMap): AppUiMap {
        val cleaned = cleanedMap(map)
        onDiskAsync { persistUpsertLocked(cleaned) }
        return cleaned
    }

    /** Explorer batch/session workers already on IO — avoid nested withContext(IO). */
    fun upsertBlocking(map: AppUiMap): AppUiMap {
        val cleaned = cleanedMap(map)
        onDiskBlocking { persistUpsertLocked(cleaned) }
        return cleaned
    }

    private fun cleanedMap(map: AppUiMap): AppUiMap = map.copy(
        packageName = map.packageName.trim(),
        appLabel = map.appLabel.trim().ifBlank { map.packageName },
        appVersionName = map.appVersionName.trim(),
        promptSummary = map.promptSummary.trim(),
    )

    private fun persistUpsertLocked(cleaned: AppUiMap) {
        val next = _maps.value
            .filterNot { it.packageName.equals(cleaned.packageName, ignoreCase = true) }
            .toMutableList()
        next.add(0, cleaned)
        _maps.value = next
        persist(next)
    }

    suspend fun delete(packageName: String): Boolean {
        val key = packageName.trim()
        if (key.isEmpty()) return false
        return onDiskAsync {
            val before = _maps.value
            val next = before.filterNot { it.packageName.equals(key, ignoreCase = true) }
            if (next.size == before.size) return@onDiskAsync false
            _maps.value = next
            persist(next)
            true
        }
    }

    fun outdatedCount(currentVersionCode: (String) -> Long?): Int = _maps.value.count { map ->
        val current = currentVersionCode(map.packageName)
        map.isOutdated(current)
    }

    /**
     * Prompt block for [packageName] when the stored map matches [currentVersionCode].
     * Returns null when missing, failed, or outdated.
     */
    fun promptSummaryFor(packageName: String?, currentVersionCode: Long?): String? {
        val map = findByPackage(packageName.orEmpty()) ?: return null
        if (!map.isInjectable(currentVersionCode)) return null
        return map.promptSummary.takeIf { it.isNotBlank() }
    }

    /**
     * Optional one-line hint when a map exists but the app updated.
     */
    fun outdatedHintFor(
        packageName: String?,
        currentVersionCode: Long?,
        localeIsRu: Boolean,
    ): String? {
        val map = findByPackage(packageName.orEmpty()) ?: return null
        if (!map.isOutdated(currentVersionCode)) return null
        return if (localeIsRu) {
            "APP UI MAP: устарела (приложение обновилось) — карта не используется."
        } else {
            "APP UI MAP: outdated (app updated) — cached map not used."
        }
    }

    private fun loadFromDisk(): List<AppUiMap> {
        if (!file.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<AppUiMapFile>(file.readText()).maps
        }.onFailure {
            VoxDebugLog.e(TAG, "failed to load app ui maps: ${it.message}")
        }.getOrDefault(emptyList())
    }

    private fun persist(maps: List<AppUiMap>) {
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(json.encodeToString(AppUiMapFile(maps)))
        }.onFailure {
            VoxDebugLog.e(TAG, "failed to persist app ui maps: ${it.message}")
        }
    }

    companion object {
        private const val TAG = "AppUiMapStore"
        const val FILE_NAME = "app_ui_maps.json"
    }
}
