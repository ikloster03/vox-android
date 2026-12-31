package ru.vox.core.data.scenarios

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import java.util.UUID
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import ru.vox.core.data.db.VoxLocalDbHelper
import ru.vox.core.data.storage.StorageDispatchers
import ru.vox.core.data.storage.StorageLoadState

/**
 * Offline store for builtin enable overrides and custom Explorer scenarios.
 */
class SqliteScenarioStore(
    private val helper: VoxLocalDbHelper,
    private val storageDispatchers: StorageDispatchers = StorageDispatchers(),
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val newId: () -> String = { UUID.randomUUID().toString() },
) : ScenarioStore {
    constructor(
        context: Context,
        storageDispatchers: StorageDispatchers = StorageDispatchers(),
    ) : this(VoxLocalDbHelper(context), storageDispatchers)

    private val lock = ReentrantLock()
    private val _loadState = MutableStateFlow<StorageLoadState>(StorageLoadState.Loading)
    private val _prefs = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    private val _customs = MutableStateFlow<List<CustomScenarioRow>>(emptyList())
    val loadState: StateFlow<StorageLoadState> = _loadState.asStateFlow()
    val prefs: StateFlow<Map<String, Boolean>> = _prefs.asStateFlow()
    val customs: StateFlow<List<CustomScenarioRow>> = _customs.asStateFlow()

    suspend fun load() {
        _loadState.value = StorageLoadState.Loading
        try {
            storageDispatchers.onIo {
                lock.withLock { refreshLocked() }
            }
            _loadState.value = StorageLoadState.Ready
        } catch (t: Throwable) {
            _loadState.value = StorageLoadState.Failed(
                kind = t.javaClass.simpleName,
                recoverable = true,
            )
        }
    }

    /** Blocking disk re-read — background only (e.g. cold bootstrap). */
    fun refresh() = onDiskBlocking {
        refreshLocked()
        if (_loadState.value !is StorageLoadState.Failed) {
            _loadState.value = StorageLoadState.Ready
        }
    }

    fun isEnabled(scenarioId: String, defaultEnabled: Boolean = true): Boolean =
        enablePrefs()[scenarioId] ?: defaultEnabled

    /**
     * In-memory snapshot after [load] / mutations. Cold callers bootstrap once via
     * [ensureBootstrappedBlocking] (agent/scenario workers only — not Compose Main).
     */
    override fun enablePrefs(): Map<String, Boolean> {
        ensureBootstrappedBlocking()
        return _prefs.value
    }

    override suspend fun setEnabled(scenarioId: String, enabled: Boolean) = onDiskAsync {
        val trimmed = scenarioId.trim()
        require(trimmed.isNotEmpty()) { "scenarioId must be non-empty" }
        val db = helper.writableDatabase
        val values = ContentValues().apply {
            put("scenario_id", trimmed)
            put("enabled", if (enabled) 1 else 0)
        }
        db.insertWithOnConflict(
            VoxLocalDbHelper.TABLE_SCENARIO_PREFS,
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE,
        )
        publish(db)
    }

    override fun listCustom(): List<CustomScenarioRow> {
        ensureBootstrappedBlocking()
        return _customs.value
    }

    override fun getCustom(id: String): CustomScenarioRow? {
        ensureBootstrappedBlocking()
        return _customs.value.firstOrNull { it.id == id }
    }

    private fun ensureBootstrappedBlocking() {
        if (_loadState.value is StorageLoadState.Ready) return
        onDiskBlocking {
            refreshLocked()
            _loadState.value = StorageLoadState.Ready
        }
    }

    override suspend fun createCustom(
        categoryId: String,
        title: String,
        prompt: String,
        mutating: Boolean,
        enabled: Boolean,
        id: String?,
    ): CustomScenarioRow = onDiskAsync {
        val cat = categoryId.trim()
        val t = title.trim()
        val p = prompt.trim()
        require(cat.isNotEmpty()) { "categoryId must be non-empty" }
        require(t.isNotEmpty()) { "title must be non-empty" }
        require(p.isNotEmpty()) { "prompt must be non-empty" }
        val now = clock()
        val row = CustomScenarioRow(
            id = id?.trim()?.takeIf { it.isNotEmpty() } ?: newId(),
            categoryId = cat,
            title = t,
            prompt = p,
            mutating = mutating,
            enabled = enabled,
            createdAtMs = now,
            updatedAtMs = now,
        )
        val db = helper.writableDatabase
        db.insertOrThrow(VoxLocalDbHelper.TABLE_CUSTOM_SCENARIOS, null, toValues(row))
        publish(db)
        row
    }

    override suspend fun updateCustom(
        id: String,
        title: String?,
        prompt: String?,
        categoryId: String?,
        mutating: Boolean?,
        enabled: Boolean?,
    ): CustomScenarioRow? = onDiskAsync {
        val db = helper.writableDatabase
        val existing = queryCustoms(db).firstOrNull { it.id == id } ?: return@onDiskAsync null
        val updated = existing.copy(
            title = title?.trim()?.takeIf { it.isNotEmpty() } ?: existing.title,
            prompt = prompt?.trim()?.takeIf { it.isNotEmpty() } ?: existing.prompt,
            categoryId = categoryId?.trim()?.takeIf { it.isNotEmpty() } ?: existing.categoryId,
            mutating = mutating ?: existing.mutating,
            enabled = enabled ?: existing.enabled,
            updatedAtMs = clock(),
        )
        val count = db.update(
            VoxLocalDbHelper.TABLE_CUSTOM_SCENARIOS,
            toValues(updated),
            "id=?",
            arrayOf(id),
        )
        if (count == 0) return@onDiskAsync null
        publish(db)
        updated
    }

    override suspend fun deleteCustom(id: String): Boolean = onDiskAsync {
        val db = helper.writableDatabase
        val deleted = db.delete(
            VoxLocalDbHelper.TABLE_CUSTOM_SCENARIOS,
            "id=?",
            arrayOf(id),
        )
        if (deleted > 0) {
            db.delete(
                VoxLocalDbHelper.TABLE_SCENARIO_PREFS,
                "scenario_id=?",
                arrayOf(id),
            )
            publish(db)
        }
        deleted > 0
    }

    private suspend fun <T> onDiskAsync(block: () -> T): T = storageDispatchers.onIo {
        lock.withLock { block() }
    }

    private fun <T> onDiskBlocking(block: () -> T): T = storageDispatchers.blockingIo {
        lock.withLock { block() }
    }

    private fun refreshLocked() {
        val db = helper.readableDatabase
        _prefs.value = queryPrefs(db)
        _customs.value = queryCustoms(db)
    }

    private fun publish(db: SQLiteDatabase) {
        _prefs.value = queryPrefs(db)
        _customs.value = queryCustoms(db)
    }

    private fun queryPrefs(db: SQLiteDatabase): Map<String, Boolean> {
        val out = linkedMapOf<String, Boolean>()
        db.query(
            VoxLocalDbHelper.TABLE_SCENARIO_PREFS,
            arrayOf("scenario_id", "enabled"),
            null,
            null,
            null,
            null,
            null,
        ).use { c ->
            while (c.moveToNext()) {
                out[c.getString(0)] = c.getInt(1) != 0
            }
        }
        return out
    }

    private fun queryCustoms(db: SQLiteDatabase): List<CustomScenarioRow> {
        val out = mutableListOf<CustomScenarioRow>()
        db.query(
            VoxLocalDbHelper.TABLE_CUSTOM_SCENARIOS,
            arrayOf(
                "id",
                "category_id",
                "title",
                "prompt",
                "mutating",
                "enabled",
                "created_at_ms",
                "updated_at_ms",
            ),
            null,
            null,
            null,
            null,
            "updated_at_ms DESC",
        ).use { c ->
            while (c.moveToNext()) {
                out += fromCursor(c)
            }
        }
        return out
    }

    private fun fromCursor(c: Cursor): CustomScenarioRow = CustomScenarioRow(
        id = c.getString(0),
        categoryId = c.getString(1),
        title = c.getString(2),
        prompt = c.getString(3),
        mutating = c.getInt(4) != 0,
        enabled = c.getInt(5) != 0,
        createdAtMs = c.getLong(6),
        updatedAtMs = c.getLong(7),
    )

    private fun toValues(row: CustomScenarioRow): ContentValues = ContentValues().apply {
        put("id", row.id)
        put("category_id", row.categoryId)
        put("title", row.title)
        put("prompt", row.prompt)
        put("mutating", if (row.mutating) 1 else 0)
        put("enabled", if (row.enabled) 1 else 0)
        put("created_at_ms", row.createdAtMs)
        put("updated_at_ms", row.updatedAtMs)
    }
}
