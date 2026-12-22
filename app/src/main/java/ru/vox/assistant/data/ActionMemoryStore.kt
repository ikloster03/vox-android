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
    val bounds: String? = null,
)

@Serializable
data class ActionRecipeStep(
    val ordinal: Int,
    val actionType: String,
    val humanLabel: String,
    val selector: ActionNodeSelector = ActionNodeSelector(),
)

@Serializable
data class ActionRecipe(
    val id: String,
    val title: String,
    val packageName: String = "",
    val appLabel: String = "",
    val enabled: Boolean = true,
    val steps: List<ActionRecipeStep> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
)

/**
 * Persistent action-recipe store for Stage 2 auto-run.
 * Thread-safe JSON file under app filesDir; Stage 1 exposes CRUD + UI only.
 */
class ActionMemoryStore(
    private val file: File,
) {
    constructor(context: Context) : this(File(context.filesDir, FILE_NAME))

    private val lock = ReentrantLock()
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    private val _recipes = MutableStateFlow<List<ActionRecipe>>(emptyList())
    val recipes: StateFlow<List<ActionRecipe>> = _recipes.asStateFlow()

    init {
        lock.withLock {
            _recipes.value = load()
        }
    }

    fun list(): List<ActionRecipe> = _recipes.value

    fun findById(id: String): ActionRecipe? =
        _recipes.value.firstOrNull { it.id == id }

    fun upsert(
        recipe: ActionRecipe,
        nowMs: Long = System.currentTimeMillis(),
    ): ActionRecipe {
        val cleanedTitle = recipe.title.trim().ifBlank { "Сценарий" }
        val toSave = recipe.copy(
            title = cleanedTitle,
            packageName = recipe.packageName.trim(),
            appLabel = recipe.appLabel.trim(),
            updatedAt = nowMs,
            createdAt = if (recipe.createdAt <= 0L) nowMs else recipe.createdAt,
        )
        return lock.withLock {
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
            VoxDebugLog.i(TAG, "upsert id=${next.id} title=${next.title} steps=${next.steps.size}")
            next
        }
    }

    fun deleteById(id: String): Boolean {
        return lock.withLock {
            val before = _recipes.value
            val next = before.filterNot { it.id == id }
            if (next.size == before.size) return@withLock false
            _recipes.value = next
            persist(next)
            VoxDebugLog.i(TAG, "delete id=$id")
            true
        }
    }

    fun setEnabled(id: String, enabled: Boolean, nowMs: Long = System.currentTimeMillis()): ActionRecipe? {
        return lock.withLock {
            val index = _recipes.value.indexOfFirst { it.id == id }
            if (index < 0) return@withLock null
            val updated = _recipes.value[index].copy(enabled = enabled, updatedAt = nowMs)
            val next = _recipes.value.toMutableList().also { it[index] = updated }
            _recipes.value = next
            persist(next)
            VoxDebugLog.i(TAG, "setEnabled id=$id enabled=$enabled")
            updated
        }
    }

    fun rename(id: String, title: String, nowMs: Long = System.currentTimeMillis()): ActionRecipe? {
        val cleaned = title.trim()
        if (cleaned.isEmpty()) return null
        return lock.withLock {
            val index = _recipes.value.indexOfFirst { it.id == id }
            if (index < 0) return@withLock null
            val updated = _recipes.value[index].copy(title = cleaned, updatedAt = nowMs)
            val next = _recipes.value.toMutableList().also { it[index] = updated }
            _recipes.value = next
            persist(next)
            VoxDebugLog.i(TAG, "rename id=$id title=$cleaned")
            updated
        }
    }

    private fun load(): List<ActionRecipe> {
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
    }
}

@Serializable
private data class ActionMemoryFile(val recipes: List<ActionRecipe> = emptyList())
