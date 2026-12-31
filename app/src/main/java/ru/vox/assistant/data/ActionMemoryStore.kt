package ru.vox.assistant.data

import android.content.Context
import java.io.File
import java.util.UUID
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ru.vox.assistant.data.actionmemory.ActionMemoryMigration
import ru.vox.core.data.storage.StorageDispatchers
import ru.vox.core.data.storage.StorageLoadState
import ru.vox.core.debug.VoxDebugLog

@Serializable
data class ActionNodeSelector(
    val packageName: String? = null,
    val viewId: String? = null,
    val cls: String? = null,
    val desc: String? = null,
    val staticText: String? = null,
    val clickable: Boolean? = null,
    val editable: Boolean? = null,
    val scrollable: Boolean? = null,
    val checkable: Boolean? = null,
    val bounds: String? = null,
)

@Serializable
data class ActionRecipeSlot(
    val name: String,
    val required: Boolean = true,
    val example: String? = null,
)

@Serializable
data class ActionRecipeStep(
    val ordinal: Int,
    val actionType: String,
    val humanLabel: String,
    val selector: ActionNodeSelector = ActionNodeSelector(),
    val slotName: String? = null,
    val argValue: String? = null,
    /** List-row disambiguator (literal and/or `{time}` placeholder). */
    val rowContext: String? = null,
)

@Serializable
data class ActionRecipe(
    val id: String,
    val title: String,
    val packageName: String = "",
    val appLabel: String = "",
    val intentKey: String = "",
    val enabled: Boolean = true,
    val steps: List<ActionRecipeStep> = emptyList(),
    val slots: List<ActionRecipeSlot> = emptyList(),
    val successCount: Int = 0,
    val failCount: Int = 0,
    val appVersionCode: Long = 0L,
    val lastUsedAt: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
) {
    /** Alias used in Stage 2 specs / matching. */
    val targetPackage: String get() = packageName

    companion object {
        const val CURRENT_SCHEMA_VERSION = 2
    }
}

/**
 * Persistent action-recipe store with Stage 2 auto-record / auto-run counters.
 * Thread-safe JSON file under app filesDir.
 */
class ActionMemoryStore(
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

    private val _recipes = MutableStateFlow<List<ActionRecipe>>(emptyList())
    val recipes: StateFlow<List<ActionRecipe>> = _recipes.asStateFlow()

    suspend fun load() {
        _loadState.value = StorageLoadState.Loading
        try {
            storageDispatchers.onIo {
                lock.withLock { bootstrapLocked() }
            }
            _loadState.value = StorageLoadState.Ready
        } catch (t: Throwable) {
            _loadState.value = StorageLoadState.Failed(t.javaClass.simpleName, recoverable = true)
        }
    }

    private fun bootstrapLocked() {
        val loaded = loadFromDisk()
        val migrated = ActionMemoryMigration.migrate(loaded)
        _recipes.value = migrated
        if (migrated != loaded) {
            persist(migrated)
        }
    }

    private fun ensureBootstrappedLocked() {
        if (_loadState.value is StorageLoadState.Ready) return
        try {
            bootstrapLocked()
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

    /** Temporary agent-coordinator bridge (roadmap 11). Not for Main UI. */
    private fun <T> onDiskBlocking(block: () -> T): T = storageDispatchers.blockingIo {
        lock.withLock {
            ensureBootstrappedLocked()
            block()
        }
    }

    fun list(): List<ActionRecipe> = _recipes.value

    fun listEnabled(): List<ActionRecipe> = _recipes.value.filter { it.enabled }

    fun findById(id: String): ActionRecipe? = _recipes.value.firstOrNull { it.id == id }

    fun upsert(recipe: ActionRecipe, nowMs: Long = System.currentTimeMillis()): ActionRecipe {
        val cleanedTitle = recipe.title.trim().ifBlank { "Сценарий" }
        val toSave = recipe.copy(
            title = cleanedTitle,
            packageName = recipe.packageName.trim(),
            appLabel = recipe.appLabel.trim(),
            intentKey = recipe.intentKey.trim(),
            slots = recipe.slots.map {
                it.copy(name = it.name.trim(), example = it.example?.trim()?.ifBlank { null })
            }.filter { it.name.isNotEmpty() },
            steps = recipe.steps.sortedBy { it.ordinal },
            schemaVersion = maxOf(recipe.schemaVersion, ActionRecipe.CURRENT_SCHEMA_VERSION),
            updatedAt = nowMs,
            createdAt = if (recipe.createdAt <= 0L) nowMs else recipe.createdAt,
            lastUsedAt = if (recipe.lastUsedAt <= 0L) recipe.lastUsedAt else recipe.lastUsedAt,
        )
        return onDiskBlocking {
            val index = _recipes.value.indexOfFirst { it.id == toSave.id }
            val next = if (index >= 0) {
                val merged = toSave.copy(createdAt = _recipes.value[index].createdAt)
                val list = _recipes.value.toMutableList().also { it[index] = merged }
                _recipes.value = list
                persist(list)
                merged
            } else {
                val withId = if (toSave.id.isBlank()) {
                    toSave.copy(id = UUID.randomUUID().toString())
                } else {
                    toSave
                }
                val list = _recipes.value + withId
                _recipes.value = list
                persist(list)
                withId
            }
            VoxDebugLog.i(
                TAG,
                "upsert id=${next.id} title=${next.title} steps=${next.steps.size} " +
                    "ok=${next.successCount} fail=${next.failCount} enabled=${next.enabled}",
            )
            next
        }
    }

    suspend fun deleteById(id: String): Boolean {
        return onDiskAsync {
            val before = _recipes.value
            val next = before.filterNot { it.id == id }
            if (next.size == before.size) return@onDiskAsync false
            _recipes.value = next
            persist(next)
            VoxDebugLog.i(TAG, "delete id=$id")
            true
        }
    }

    suspend fun setEnabled(
        id: String,
        enabled: Boolean,
        nowMs: Long = System.currentTimeMillis(),
    ): ActionRecipe? {
        return onDiskAsync {
            val index = _recipes.value.indexOfFirst { it.id == id }
            if (index < 0) return@onDiskAsync null
            val updated = _recipes.value[index].copy(
                enabled = enabled,
                // Manual re-enable clears consecutive failure streak so auto-run can try again.
                failCount = if (enabled) 0 else _recipes.value[index].failCount,
                updatedAt = nowMs,
            )
            val next = _recipes.value.toMutableList().also { it[index] = updated }
            _recipes.value = next
            persist(next)
            VoxDebugLog.i(TAG, "setEnabled id=$id enabled=$enabled")
            updated
        }
    }

    suspend fun rename(
        id: String,
        title: String,
        nowMs: Long = System.currentTimeMillis(),
    ): ActionRecipe? {
        val cleaned = title.trim()
        if (cleaned.isEmpty()) return null
        return onDiskAsync {
            val index = _recipes.value.indexOfFirst { it.id == id }
            if (index < 0) return@onDiskAsync null
            val updated = _recipes.value[index].copy(title = cleaned, updatedAt = nowMs)
            val next = _recipes.value.toMutableList().also { it[index] = updated }
            _recipes.value = next
            persist(next)
            VoxDebugLog.i(TAG, "rename id=$id title=$cleaned")
            updated
        }
    }

    /**
     * Marks a successful local replay or healed run.
     */
    fun recordSuccess(id: String, nowMs: Long = System.currentTimeMillis()): ActionRecipe? {
        return onDiskBlocking {
            val index = _recipes.value.indexOfFirst { it.id == id }
            if (index < 0) return@onDiskBlocking null
            val current = _recipes.value[index]
            val updated = current.copy(
                successCount = current.successCount + 1,
                failCount = 0,
                enabled = true,
                lastUsedAt = nowMs,
                updatedAt = nowMs,
            )
            val next = _recipes.value.toMutableList().also { it[index] = updated }
            _recipes.value = next
            persist(next)
            VoxDebugLog.i(TAG, "recordSuccess id=$id successCount=${updated.successCount}")
            updated
        }
    }

    /**
     * Increments [ActionRecipe.failCount]; disables auto-run when threshold is reached.
     */
    fun recordFailure(
        id: String,
        nowMs: Long = System.currentTimeMillis(),
        disableAt: Int = FAIL_DISABLE_THRESHOLD,
    ): ActionRecipe? {
        return onDiskBlocking {
            val index = _recipes.value.indexOfFirst { it.id == id }
            if (index < 0) return@onDiskBlocking null
            val current = _recipes.value[index]
            val fails = current.failCount + 1
            val updated = current.copy(
                failCount = fails,
                enabled = if (fails >= disableAt) false else current.enabled,
                lastUsedAt = nowMs,
                updatedAt = nowMs,
            )
            val next = _recipes.value.toMutableList().also { it[index] = updated }
            _recipes.value = next
            persist(next)
            VoxDebugLog.i(
                TAG,
                "recordFailure id=$id failCount=$fails enabled=${updated.enabled}",
            )
            updated
        }
    }

    /**
     * Replaces steps/selectors after a successful LLM heal and resets failure streak.
     */
    fun heal(
        id: String,
        steps: List<ActionRecipeStep>,
        slots: List<ActionRecipeSlot>,
        intentKey: String,
        packageName: String,
        appLabel: String,
        appVersionCode: Long,
        title: String? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): ActionRecipe? {
        return onDiskBlocking {
            val index = _recipes.value.indexOfFirst { it.id == id }
            if (index < 0) return@onDiskBlocking null
            val current = _recipes.value[index]
            val updated = current.copy(
                title = title?.trim()?.ifBlank { current.title } ?: current.title,
                intentKey = intentKey.trim().ifBlank { current.intentKey },
                packageName = packageName.trim().ifBlank { current.packageName },
                appLabel = appLabel.trim().ifBlank { current.appLabel },
                steps = steps.sortedBy { it.ordinal },
                slots = slots,
                appVersionCode = appVersionCode,
                schemaVersion = ActionRecipe.CURRENT_SCHEMA_VERSION,
                successCount = current.successCount + 1,
                failCount = 0,
                enabled = true,
                lastUsedAt = nowMs,
                updatedAt = nowMs,
            )
            val next = _recipes.value.toMutableList().also { it[index] = updated }
            _recipes.value = next
            persist(next)
            VoxDebugLog.i(TAG, "heal id=$id steps=${updated.steps.size} ver=$appVersionCode")
            updated
        }
    }

    private fun loadFromDisk(): List<ActionRecipe> {
        if (!file.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<ActionMemoryFile>(file.readText()).recipes
        }.getOrElse {
            VoxDebugLog.w(TAG, "failed to load action memory: ${it.message}")
            emptyList()
        }
    }

    private fun persist(recipes: List<ActionRecipe>) {
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(json.encodeToString(ActionMemoryFile(recipes)))
        }.onFailure {
            VoxDebugLog.e(TAG, "failed to persist action memory: ${it.message}")
        }
    }

    companion object {
        private const val TAG = "ActionMemory"
        const val FILE_NAME = "action_memory.json"
        const val FAIL_DISABLE_THRESHOLD = 3
    }
}

@Serializable
private data class ActionMemoryFile(val recipes: List<ActionRecipe> = emptyList())
