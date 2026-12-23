package ru.vox.core.data.db

import android.content.ContentValues
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.vox.core.data.notes.SqliteVoxNotesStore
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
        val projectId = writable.insertOrThrow(VoxLocalDbHelper.TABLE_TASK_PROJECTS, null, projectValues)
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
        val tasks = tasksStore.listTasks()
        assertEquals(1, tasks.size)
        assertEquals("Отчёт", tasks[0].title)
        assertEquals("Работа", tasks[0].projectName)

        // Notes CRUD works on upgraded DB.
        val notesStore = SqliteVoxNotesStore(v2)
        val notebook = notesStore.createNotebook("Идеи")
        val note = notesStore.createNote("Черновик", content = "текст", notebookId = notebook.id)
        assertEquals("Черновик", note.title)
        assertEquals("Идеи", note.notebookName)

        v2.close()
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
}
