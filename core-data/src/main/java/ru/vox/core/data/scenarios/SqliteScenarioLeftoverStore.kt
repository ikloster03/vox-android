package ru.vox.core.data.scenarios

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import ru.vox.core.data.db.VoxLocalDbHelper
import ru.vox.core.data.storage.StorageDispatchers

class SqliteScenarioLeftoverStore(
    private val helper: VoxLocalDbHelper,
    private val storageDispatchers: StorageDispatchers = StorageDispatchers(),
) : ScenarioLeftoverStore {
    constructor(
        context: Context,
        storageDispatchers: StorageDispatchers = StorageDispatchers(),
    ) : this(VoxLocalDbHelper(context), storageDispatchers)

    private val lock = ReentrantLock()

    override suspend fun list(packageName: String, kind: String): List<String> = onDisk {
        helper.readableDatabase.query(
            VoxLocalDbHelper.TABLE_SCENARIO_LEFTOVERS,
            arrayOf("label"),
            "package_name=? COLLATE NOCASE AND kind=?",
            arrayOf(packageName.trim(), kind),
            null,
            null,
            "id ASC",
        ).use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0)) }
        }
    }

    override suspend fun put(packageName: String, kind: String, label: String, createdAtMs: Long) =
        onDisk {
            val values = ContentValues().apply {
                put("kind", kind)
                put("package_name", packageName.trim())
                put("label", label.trim())
                put("created_at_ms", createdAtMs)
            }
            helper.writableDatabase.insertWithOnConflict(
                VoxLocalDbHelper.TABLE_SCENARIO_LEFTOVERS,
                null,
                values,
                SQLiteDatabase.CONFLICT_REPLACE,
            )
            Unit
        }

    override suspend fun remove(packageName: String, kind: String, label: String) = onDisk {
        helper.writableDatabase.delete(
            VoxLocalDbHelper.TABLE_SCENARIO_LEFTOVERS,
            "package_name=? COLLATE NOCASE AND kind=? AND label=?",
            arrayOf(packageName.trim(), kind, label.trim()),
        )
        Unit
    }

    private suspend fun <T> onDisk(block: () -> T): T = storageDispatchers.onIo {
        lock.withLock { block() }
    }
}
