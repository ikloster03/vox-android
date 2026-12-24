package ru.vox.core.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Shared offline SQLite for Vox built-in data (Tasks + Notes).
 */
class VoxLocalDbHelper(
    context: Context,
    name: String = DATABASE_NAME,
    version: Int = DATABASE_VERSION,
) : SQLiteOpenHelper(context.applicationContext, name, null, version) {

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        createTasksSchema(db)
        createNotesSchema(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            createNotesSchema(db)
        }
    }

    private fun createTasksSchema(db: SQLiteDatabase) {
        db.execSQL(SQL_CREATE_TASK_PROJECTS)
        db.execSQL(SQL_CREATE_TASKS)
        db.execSQL(SQL_INDEX_TASKS_PROJECT)
        db.execSQL(SQL_INDEX_TASKS_COMPLETED)
        db.execSQL(SQL_INDEX_TASKS_DEADLINE)
    }

    private fun createNotesSchema(db: SQLiteDatabase) {
        db.execSQL(SQL_CREATE_NOTE_NOTEBOOKS)
        db.execSQL(SQL_CREATE_NOTES)
        db.execSQL(SQL_INDEX_NOTES_NOTEBOOK)
        db.execSQL(SQL_INDEX_NOTES_UPDATED)
    }

    companion object {
        const val DATABASE_NAME = "vox_local.db"
        const val DATABASE_VERSION = 2

        const val TABLE_TASK_PROJECTS = "task_projects"
        const val TABLE_TASKS = "tasks"
        const val TABLE_NOTE_NOTEBOOKS = "note_notebooks"
        const val TABLE_NOTES = "notes"

        private const val SQL_CREATE_TASK_PROJECTS = """
            CREATE TABLE $TABLE_TASK_PROJECTS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL COLLATE NOCASE UNIQUE,
                created_at_ms INTEGER NOT NULL,
                sort_order INTEGER NOT NULL DEFAULT 0
            )
        """

        private const val SQL_CREATE_TASKS = """
            CREATE TABLE $TABLE_TASKS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                description TEXT,
                project_id INTEGER,
                is_completed INTEGER NOT NULL DEFAULT 0,
                start_time_ms INTEGER,
                end_time_ms INTEGER,
                deadline_ms INTEGER,
                created_at_ms INTEGER NOT NULL,
                updated_at_ms INTEGER NOT NULL,
                completed_at_ms INTEGER,
                FOREIGN KEY(project_id) REFERENCES $TABLE_TASK_PROJECTS(id) ON DELETE SET NULL
            )
        """

        private const val SQL_INDEX_TASKS_PROJECT =
            "CREATE INDEX IF NOT EXISTS idx_tasks_project ON $TABLE_TASKS(project_id)"
        private const val SQL_INDEX_TASKS_COMPLETED =
            "CREATE INDEX IF NOT EXISTS idx_tasks_completed ON $TABLE_TASKS(is_completed)"
        private const val SQL_INDEX_TASKS_DEADLINE =
            "CREATE INDEX IF NOT EXISTS idx_tasks_deadline ON $TABLE_TASKS(deadline_ms)"

        private const val SQL_CREATE_NOTE_NOTEBOOKS = """
            CREATE TABLE IF NOT EXISTS $TABLE_NOTE_NOTEBOOKS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL COLLATE NOCASE UNIQUE,
                created_at_ms INTEGER NOT NULL,
                sort_order INTEGER NOT NULL DEFAULT 0
            )
        """

        private const val SQL_CREATE_NOTES = """
            CREATE TABLE IF NOT EXISTS $TABLE_NOTES (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                content TEXT,
                notebook_id INTEGER,
                preserve_original_text INTEGER NOT NULL DEFAULT 0,
                created_at_ms INTEGER NOT NULL,
                updated_at_ms INTEGER NOT NULL,
                FOREIGN KEY(notebook_id) REFERENCES $TABLE_NOTE_NOTEBOOKS(id) ON DELETE SET NULL
            )
        """

        private const val SQL_INDEX_NOTES_NOTEBOOK =
            "CREATE INDEX IF NOT EXISTS idx_notes_notebook ON $TABLE_NOTES(notebook_id)"
        private const val SQL_INDEX_NOTES_UPDATED =
            "CREATE INDEX IF NOT EXISTS idx_notes_updated ON $TABLE_NOTES(updated_at_ms)"
    }
}
