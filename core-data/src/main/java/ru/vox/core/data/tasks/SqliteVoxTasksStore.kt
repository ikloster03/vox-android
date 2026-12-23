package ru.vox.core.data.tasks

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import ru.vox.core.data.db.VoxLocalDbHelper

class SqliteVoxTasksStore(
    private val helper: VoxLocalDbHelper,
    private val clock: () -> Long = { System.currentTimeMillis() },
) : VoxTasksStore {
    constructor(context: Context) : this(VoxLocalDbHelper(context))

    private val lock = ReentrantLock()
    private val _projects = MutableStateFlow<List<TaskProject>>(emptyList())
    private val _tasks = MutableStateFlow<List<VoxTask>>(emptyList())
    override val projects: StateFlow<List<TaskProject>> = _projects.asStateFlow()
    override val tasks: StateFlow<List<VoxTask>> = _tasks.asStateFlow()

    init {
        refresh()
    }

    fun refresh() = lock.withLock {
        val db = helper.readableDatabase
        _projects.value = queryProjects(db)
        _tasks.value = queryAllTasks(db)
    }

    override fun listProjects(): List<TaskProject> = lock.withLock {
        queryProjects(helper.readableDatabase)
    }

    override fun getProject(id: Long): TaskProject? = lock.withLock {
        getProjectLocked(helper.readableDatabase, id)
    }

    override fun findProjectByName(name: String): TaskProject? = lock.withLock {
        val key = name.trim()
        if (key.isEmpty()) return null
        findProjectByNameLocked(helper.readableDatabase, key)
    }

    override fun createProject(name: String): TaskProject = lock.withLock {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Project name must be non-empty" }
        val db = helper.writableDatabase
        findProjectByNameLocked(db, trimmed)?.let { return it }
        val now = clock()
        val sort = countProjects(db)
        val values = ContentValues().apply {
            put("name", trimmed)
            put("created_at_ms", now)
            put("sort_order", sort)
        }
        val id = db.insertOrThrow(VoxLocalDbHelper.TABLE_TASK_PROJECTS, null, values)
        val project = TaskProject(id, trimmed, now, sort)
        publish(db)
        project
    }

    override fun renameProject(id: Long, newName: String): TaskProject? = lock.withLock {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return null
        val db = helper.writableDatabase
        val conflict = findProjectByNameLocked(db, trimmed)
        if (conflict != null && conflict.id != id) return null
        val values = ContentValues().apply { put("name", trimmed) }
        val updated = db.update(
            VoxLocalDbHelper.TABLE_TASK_PROJECTS,
            values,
            "id=?",
            arrayOf(id.toString()),
        )
        if (updated == 0) return null
        publish(db)
        getProjectLocked(db, id)
    }

    override fun deleteProject(id: Long): Boolean = lock.withLock {
        val db = helper.writableDatabase
        val deleted = db.delete(
            VoxLocalDbHelper.TABLE_TASK_PROJECTS,
            "id=?",
            arrayOf(id.toString()),
        )
        if (deleted > 0) {
            publish(db)
        }
        deleted > 0
    }

    override fun getOrCreateProject(name: String): TaskProject {
        findProjectByName(name)?.let { return it }
        return createProject(name)
    }

    override fun listTasks(filter: TaskListFilter): List<VoxTask> = lock.withLock {
        queryAllTasks(helper.readableDatabase)
            .filter { matches(it, filter) }
            .sortedWith(
                compareBy<VoxTask> { it.isCompleted }
                    .thenBy { it.deadlineMs ?: Long.MAX_VALUE }
                    .thenByDescending { it.updatedAtMs },
            )
    }

    override fun getTask(id: Long): VoxTask? = lock.withLock {
        getTaskLocked(helper.readableDatabase, id)
    }

    override fun findTaskByTitle(title: String, preferActive: Boolean): VoxTask? = lock.withLock {
        val key = title.trim()
        if (key.isEmpty()) return null
        val all = queryAllTasks(helper.readableDatabase)
        val exact = all.filter { it.title.equals(key, ignoreCase = true) }
        val matches = exact.ifEmpty {
            all.filter { it.title.contains(key, ignoreCase = true) }
        }
        if (matches.isEmpty()) return null
        if (preferActive) matches.firstOrNull { !it.isCompleted } ?: matches.first()
        else matches.first()
    }

    override fun createTask(
        title: String,
        description: String?,
        projectId: Long?,
        startTimeMs: Long?,
        endTimeMs: Long?,
        deadlineMs: Long?,
    ): VoxTask = lock.withLock {
        val trimmed = title.trim()
        require(trimmed.isNotEmpty()) { "Task title must be non-empty" }
        val db = helper.writableDatabase
        val project = projectId?.let { getProjectLocked(db, it) }
        val now = clock()
        val values = ContentValues().apply {
            put("title", trimmed)
            put("description", description?.trim()?.takeIf { it.isNotEmpty() })
            if (project != null) put("project_id", project.id) else putNull("project_id")
            put("is_completed", 0)
            putNullableLong("start_time_ms", startTimeMs)
            putNullableLong("end_time_ms", endTimeMs)
            putNullableLong("deadline_ms", deadlineMs)
            put("created_at_ms", now)
            put("updated_at_ms", now)
            putNull("completed_at_ms")
        }
        val id = db.insertOrThrow(VoxLocalDbHelper.TABLE_TASKS, null, values)
        publish(db)
        getTaskLocked(db, id)!!
    }

    override fun updateTask(id: Long, patch: TaskPatch): VoxTask? = lock.withLock {
        val db = helper.writableDatabase
        val current = getTaskLocked(db, id) ?: return null
        val now = clock()
        val values = ContentValues().apply {
            put("updated_at_ms", now)
            patch.title?.trim()?.takeIf { it.isNotEmpty() }?.let { put("title", it) }
            patch.description?.let { opt ->
                val v = opt.value?.trim()?.takeIf { it.isNotEmpty() }
                if (v == null) putNull("description") else put("description", v)
            }
            patch.project?.let { opt ->
                if (opt.projectId == null) putNull("project_id") else put("project_id", opt.projectId)
            }
            patch.startTimeMs?.let { putNullableLong("start_time_ms", it.value) }
            patch.endTimeMs?.let { putNullableLong("end_time_ms", it.value) }
            patch.deadlineMs?.let { putNullableLong("deadline_ms", it.value) }
            patch.isCompleted?.let { completed ->
                put("is_completed", if (completed) 1 else 0)
                if (completed) {
                    put("completed_at_ms", current.completedAtMs ?: now)
                } else {
                    putNull("completed_at_ms")
                }
            }
        }
        db.update(VoxLocalDbHelper.TABLE_TASKS, values, "id=?", arrayOf(id.toString()))
        publish(db)
        getTaskLocked(db, id)
    }

    override fun setCompleted(id: Long, completed: Boolean): VoxTask? =
        updateTask(id, TaskPatch(isCompleted = completed))

    override fun deleteTask(id: Long): Boolean = lock.withLock {
        val db = helper.writableDatabase
        val deleted = db.delete(
            VoxLocalDbHelper.TABLE_TASKS,
            "id=?",
            arrayOf(id.toString()),
        )
        if (deleted > 0) publish(db)
        deleted > 0
    }

    private fun publish(db: SQLiteDatabase) {
        _projects.value = queryProjects(db)
        _tasks.value = queryAllTasks(db)
    }

    private fun queryProjects(db: SQLiteDatabase): List<TaskProject> {
        val out = mutableListOf<TaskProject>()
        db.rawQuery(
            "SELECT * FROM ${VoxLocalDbHelper.TABLE_TASK_PROJECTS} ORDER BY sort_order ASC, id ASC",
            null,
        ).use { c ->
            while (c.moveToNext()) out += readProject(c)
        }
        return out
    }

    private fun queryAllTasks(db: SQLiteDatabase): List<VoxTask> {
        val sql = """
            SELECT t.*, p.name AS project_name
            FROM ${VoxLocalDbHelper.TABLE_TASKS} t
            LEFT JOIN ${VoxLocalDbHelper.TABLE_TASK_PROJECTS} p ON p.id = t.project_id
            ORDER BY t.updated_at_ms DESC
        """.trimIndent()
        val out = mutableListOf<VoxTask>()
        db.rawQuery(sql, null).use { c ->
            while (c.moveToNext()) out += readTask(c)
        }
        return out
    }

    private fun getTaskLocked(db: SQLiteDatabase, id: Long): VoxTask? {
        val sql = """
            SELECT t.*, p.name AS project_name
            FROM ${VoxLocalDbHelper.TABLE_TASKS} t
            LEFT JOIN ${VoxLocalDbHelper.TABLE_TASK_PROJECTS} p ON p.id = t.project_id
            WHERE t.id=?
        """.trimIndent()
        return db.rawQuery(sql, arrayOf(id.toString())).use { c ->
            if (c.moveToFirst()) readTask(c) else null
        }
    }

    private fun getProjectLocked(db: SQLiteDatabase, id: Long): TaskProject? =
        db.rawQuery(
            "SELECT * FROM ${VoxLocalDbHelper.TABLE_TASK_PROJECTS} WHERE id=?",
            arrayOf(id.toString()),
        ).use { c -> if (c.moveToFirst()) readProject(c) else null }

    private fun findProjectByNameLocked(db: SQLiteDatabase, name: String): TaskProject? =
        db.rawQuery(
            "SELECT * FROM ${VoxLocalDbHelper.TABLE_TASK_PROJECTS} WHERE name=? COLLATE NOCASE LIMIT 1",
            arrayOf(name),
        ).use { c -> if (c.moveToFirst()) readProject(c) else null }

    private fun countProjects(db: SQLiteDatabase): Int =
        db.rawQuery("SELECT COUNT(*) FROM ${VoxLocalDbHelper.TABLE_TASK_PROJECTS}", null).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }

    private fun readProject(c: Cursor): TaskProject = TaskProject(
        id = c.getLong(c.getColumnIndexOrThrow("id")),
        name = c.getString(c.getColumnIndexOrThrow("name")),
        createdAtMs = c.getLong(c.getColumnIndexOrThrow("created_at_ms")),
        sortOrder = c.getInt(c.getColumnIndexOrThrow("sort_order")),
    )

    private fun readTask(c: Cursor): VoxTask {
        val projectIdIdx = c.getColumnIndexOrThrow("project_id")
        val projectNameIdx = c.getColumnIndex("project_name")
        return VoxTask(
            id = c.getLong(c.getColumnIndexOrThrow("id")),
            title = c.getString(c.getColumnIndexOrThrow("title")),
            description = c.getStringOrNull(c.getColumnIndexOrThrow("description")),
            projectId = if (c.isNull(projectIdIdx)) null else c.getLong(projectIdIdx),
            projectName = if (projectNameIdx >= 0) c.getStringOrNull(projectNameIdx) else null,
            isCompleted = c.getInt(c.getColumnIndexOrThrow("is_completed")) != 0,
            startTimeMs = c.getLongOrNull(c.getColumnIndexOrThrow("start_time_ms")),
            endTimeMs = c.getLongOrNull(c.getColumnIndexOrThrow("end_time_ms")),
            deadlineMs = c.getLongOrNull(c.getColumnIndexOrThrow("deadline_ms")),
            createdAtMs = c.getLong(c.getColumnIndexOrThrow("created_at_ms")),
            updatedAtMs = c.getLong(c.getColumnIndexOrThrow("updated_at_ms")),
            completedAtMs = c.getLongOrNull(c.getColumnIndexOrThrow("completed_at_ms")),
        )
    }

    private fun matches(task: VoxTask, filter: TaskListFilter): Boolean {
        if (filter.completedOnly && !task.isCompleted) return false
        if (!filter.includeCompleted && !filter.completedOnly && task.isCompleted) return false
        if (filter.unassignedOnly && task.projectId != null) return false
        if (filter.projectId != null && task.projectId != filter.projectId) return false
        val q = filter.query?.trim().orEmpty()
        if (q.isNotEmpty()) {
            val hay = listOfNotNull(task.title, task.description, task.projectName)
                .joinToString(" ")
            if (!hay.contains(q, ignoreCase = true)) return false
        }
        return matchesDue(task, filter.dueFilter, filter.nowMs)
    }

    private fun matchesDue(task: VoxTask, due: TaskDueFilter, nowMs: Long): Boolean {
        val deadline = task.deadlineMs
        return when (due) {
            TaskDueFilter.ANY -> true
            TaskDueFilter.HAS_DEADLINE -> deadline != null
            TaskDueFilter.NO_DEADLINE -> deadline == null
            TaskDueFilter.OVERDUE -> deadline != null && deadline < nowMs && !task.isCompleted
            TaskDueFilter.DUE_TODAY -> deadline != null && isSameDay(deadline, nowMs)
            TaskDueFilter.DUE_THIS_WEEK -> {
                if (deadline == null) false
                else {
                    val weekEnd = nowMs + 7L * 24 * 60 * 60 * 1000
                    deadline in nowMs..weekEnd
                }
            }
        }
    }

    private fun isSameDay(aMs: Long, bMs: Long): Boolean {
        val day = 24L * 60 * 60 * 1000
        return aMs / day == bMs / day
    }

    private fun ContentValues.putNullableLong(key: String, value: Long?) {
        if (value == null) putNull(key) else put(key, value)
    }

    private fun Cursor.getStringOrNull(index: Int): String? =
        if (isNull(index)) null else getString(index)

    private fun Cursor.getLongOrNull(index: Int): Long? =
        if (isNull(index)) null else getLong(index)
}
