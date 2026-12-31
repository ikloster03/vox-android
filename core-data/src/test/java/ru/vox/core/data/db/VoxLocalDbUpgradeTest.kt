package ru.vox.core.data.db

import android.content.ContentValues
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.vox.core.data.notes.SqliteVoxNotesStore
import ru.vox.core.data.scenarios.SqliteScenarioStore
import ru.vox.core.data.tasks.SqliteVoxTasksStore

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class VoxLocalDbUpgradeTest {

    @Test
    fun upgrade_v1_to_v2_createsNotesTables_andKeepsTasks() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "vox_upgrade_test_${System.nanoTime()}.db"
        context.deleteDatabase(dbName)

        // Create v1 schema only (tasks).
        val v1 = VoxLocalDbHelper(context, name = dbName, version = 1)
        val writable = v1.writableDatabase
        val projectValues = ContentValues().apply {
            put("name", "Работа")
            put("created_at_ms", 1L)
            put("sort_order", 0)
        }
        val projectId = writable.insertOrThrow(
            VoxLocalDbHelper.TABLE_TASK_PROJECTS,
            null,
            projectValues,
        )
        val taskValues = ContentValues().apply {
            put("title", "Отчёт")
            put("project_id", projectId)
            put("is_completed", 0)
            put("created_at_ms", 1L)
            put("updated_at_ms", 1L)
        }
        writable.insertOrThrow(VoxLocalDbHelper.TABLE_TASKS, null, taskValues)
        v1.close()

        // Open as v2 — triggers onUpgrade.
        val v2 = VoxLocalDbHelper(context, name = dbName, version = 2)
        val db = v2.writableDatabase
        assertEquals(2, db.version)

        // Notes tables exist.
        db.rawQuery(
            "SELECT name FROM sqlite_master WHERE type='table' AND name=?",
            arrayOf(VoxLocalDbHelper.TABLE_NOTE_NOTEBOOKS),
        ).use { c ->
            assertTrue(c.moveToFirst())
        }
        db.rawQuery(
            "SELECT name FROM sqlite_master WHERE type='table' AND name=?",
            arrayOf(VoxLocalDbHelper.TABLE_NOTES),
        ).use { c ->
            assertTrue(c.moveToFirst())
        }

        // Tasks intact.
        val tasksStore = SqliteVoxTasksStore(v2)
        val tasks = runBlocking { tasksStore.listTasks() }
        assertEquals(1, tasks.size)
        assertEquals("Отчёт", tasks[0].title)
        assertEquals("Работа", tasks[0].projectName)

        // Notes CRUD works on upgraded DB.
        val notesStore = SqliteVoxNotesStore(v2)
        val notebook = runBlocking { notesStore.createNotebook("Идеи") }
        val note =
            runBlocking {
                notesStore.createNote("Черновик", content = "текст", notebookId = notebook.id)
            }
        assertEquals("Черновик", note.title)
        assertEquals("Идеи", note.notebookName)

        v2.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun upgrade_v2_to_v3_createsScenarioTables_andKeepsTasksNotes() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "vox_upgrade_v3_${System.nanoTime()}.db"
        context.deleteDatabase(dbName)

        val v2 = VoxLocalDbHelper(context, name = dbName, version = 2)
        val notesStore = SqliteVoxNotesStore(v2)
        val tasksStore = SqliteVoxTasksStore(v2)
        runBlocking { tasksStore.createTask("Сохранить") }
        runBlocking { notesStore.createNote("Заметка", content = "ok") }
        v2.readableDatabase.rawQuery(
            "SELECT name FROM sqlite_master WHERE type='table' AND name=?",
            arrayOf(VoxLocalDbHelper.TABLE_CUSTOM_SCENARIOS),
        ).use { c -> assertFalse(c.moveToFirst()) }
        v2.close()

        val v3 = VoxLocalDbHelper(context, name = dbName, version = 3)
        val db = v3.writableDatabase
        assertEquals(3, db.version)
        assertTableExists(db, VoxLocalDbHelper.TABLE_SCENARIO_PREFS)
        assertTableExists(db, VoxLocalDbHelper.TABLE_CUSTOM_SCENARIOS)

        assertEquals(1, runBlocking { SqliteVoxTasksStore(v3).listTasks() }.size)
        assertEquals(1, runBlocking { SqliteVoxNotesStore(v3).listNotes() }.size)

        val scenarios = SqliteScenarioStore(v3)
        runBlocking {
            scenarios.setEnabled("clocks.alarm.create", false)
            assertFalse(scenarios.isEnabled("clocks.alarm.create", defaultEnabled = true))
            val custom = scenarios.createCustom(
                categoryId = "clocks",
                title = "Мой тест",
                prompt = "Открой часы",
            )
            assertEquals("Мой тест", scenarios.getCustom(custom.id)?.title)
        }

        v3.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun fresh_v3_createsAllSchemas() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "vox_fresh_v3_${System.nanoTime()}.db"
        context.deleteDatabase(dbName)
        val helper = VoxLocalDbHelper(context, name = dbName, version = 3)
        val db = helper.writableDatabase
        val tables = mutableListOf<String>()
        db.rawQuery("SELECT name FROM sqlite_master WHERE type='table'", null).use { c ->
            while (c.moveToNext()) tables += c.getString(0)
        }
        assertTrue(tables.contains(VoxLocalDbHelper.TABLE_TASKS))
        assertTrue(tables.contains(VoxLocalDbHelper.TABLE_NOTES))
        assertTrue(tables.contains(VoxLocalDbHelper.TABLE_NOTE_NOTEBOOKS))
        assertTrue(tables.contains(VoxLocalDbHelper.TABLE_SCENARIO_PREFS))
        assertTrue(tables.contains(VoxLocalDbHelper.TABLE_CUSTOM_SCENARIOS))
        helper.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun upgrade_v3_to_v4_createsLeftovers_andKeepsScenarios() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "vox_upgrade_v4_${System.nanoTime()}.db"
        context.deleteDatabase(dbName)

        val v3 = VoxLocalDbHelper(context, name = dbName, version = 3)
        val scenarios = SqliteScenarioStore(v3)
        runBlocking { scenarios.setEnabled("clocks.worldclock.add_city", false) }
        v3.close()

        val v4 = VoxLocalDbHelper(context, name = dbName, version = 4)
        val db = v4.writableDatabase
        assertEquals(4, db.version)
        assertTableExists(db, VoxLocalDbHelper.TABLE_SCENARIO_LEFTOVERS)
        val upgradedScenarios = SqliteScenarioStore(v4)
        runBlocking { upgradedScenarios.load() }
        assertFalse(upgradedScenarios.isEnabled("clocks.worldclock.add_city", true))
        val leftovers = ru.vox.core.data.scenarios.SqliteScenarioLeftoverStore(v4)
        runBlocking {
            leftovers.put("com.android.deskclock", "world_city", "Токио", 1L)
            assertEquals(listOf("Токио"), leftovers.list("com.android.deskclock", "world_city"))
            leftovers.remove("com.android.deskclock", "world_city", "Токио")
            assertEquals(emptyList<String>(), leftovers.list("com.android.deskclock", "world_city"))
        }
        v4.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun fresh_v4_createsLeftoversTable() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "vox_fresh_v4_${System.nanoTime()}.db"
        context.deleteDatabase(dbName)
        val helper = VoxLocalDbHelper(context, name = dbName, version = 4)
        val db = helper.writableDatabase
        assertTableExists(db, VoxLocalDbHelper.TABLE_SCENARIO_LEFTOVERS)
        assertTableExists(db, VoxLocalDbHelper.TABLE_SCENARIO_PREFS)
        helper.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun fresh_v2_createsBothSchemas() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "vox_fresh_v2_${System.nanoTime()}.db"
        context.deleteDatabase(dbName)
        val helper = VoxLocalDbHelper(context, name = dbName, version = 2)
        val db = helper.writableDatabase
        val tables = mutableListOf<String>()
        db.rawQuery("SELECT name FROM sqlite_master WHERE type='table'", null).use { c ->
            while (c.moveToNext()) tables += c.getString(0)
        }
        assertTrue(tables.contains(VoxLocalDbHelper.TABLE_TASKS))
        assertTrue(tables.contains(VoxLocalDbHelper.TABLE_NOTES))
        assertTrue(tables.contains(VoxLocalDbHelper.TABLE_NOTE_NOTEBOOKS))
        helper.close()
        context.deleteDatabase(dbName)
    }

    private fun assertTableExists(db: android.database.sqlite.SQLiteDatabase, name: String) {
        db.rawQuery(
            "SELECT name FROM sqlite_master WHERE type='table' AND name=?",
            arrayOf(name),
        ).use { c ->
            assertTrue("missing table $name", c.moveToFirst())
        }
    }
}
