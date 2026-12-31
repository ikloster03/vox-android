package ru.vox.core.data.notes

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
import ru.vox.core.data.storage.StorageDispatchers
import ru.vox.core.data.storage.StorageLoadState

class SqliteVoxNotesStore(
    private val helper: VoxLocalDbHelper,
    private val storageDispatchers: StorageDispatchers = StorageDispatchers(),
    private val clock: () -> Long = { System.currentTimeMillis() },
) : VoxNotesStore {
    constructor(
        context: Context,
        storageDispatchers: StorageDispatchers = StorageDispatchers(),
    ) : this(VoxLocalDbHelper(context), storageDispatchers)

    private val lock = ReentrantLock()
    private val _loadState = MutableStateFlow<StorageLoadState>(StorageLoadState.Loading)
    private val _notebooks = MutableStateFlow<List<NoteNotebook>>(emptyList())
    private val _notes = MutableStateFlow<List<VoxNote>>(emptyList())
    override val loadState: StateFlow<StorageLoadState> = _loadState.asStateFlow()
    override val notebooks: StateFlow<List<NoteNotebook>> = _notebooks.asStateFlow()
    override val notes: StateFlow<List<VoxNote>> = _notes.asStateFlow()

    override suspend fun load() {
        _loadState.value = StorageLoadState.Loading
        try {
            storageDispatchers.onIoSerialized {
                lock.withLock {
                    val db = helper.readableDatabase
                    _notebooks.value = queryNotebooks(db)
                    _notes.value = queryAllNotes(db)
                }
            }
            _loadState.value = StorageLoadState.Ready
        } catch (t: Throwable) {
            // Keep any previously published snapshot — never empty-replace on failure.
            _loadState.value = StorageLoadState.Failed(
                kind = t.javaClass.simpleName,
                recoverable = true,
            )
        }
    }

    override suspend fun listNotebooks(): List<NoteNotebook> = storageDispatchers.onIo {
        lock.withLock { queryNotebooks(helper.readableDatabase) }
    }

    override suspend fun getNotebook(id: Long): NoteNotebook? = storageDispatchers.onIo {
        lock.withLock { getNotebookLocked(helper.readableDatabase, id) }
    }

    override suspend fun findNotebookByName(name: String): NoteNotebook? = storageDispatchers.onIo {
        lock.withLock {
            val key = name.trim()
            if (key.isEmpty()) return@withLock null
            findNotebookByNameLocked(helper.readableDatabase, key)
        }
    }

    override suspend fun createNotebook(name: String): NoteNotebook =
        storageDispatchers.onIoSerialized {
            lock.withLock {
                val trimmed = name.trim()
                require(trimmed.isNotEmpty()) { "Notebook name must be non-empty" }
                val db = helper.writableDatabase
                findNotebookByNameLocked(db, trimmed)?.let { return@withLock it }
                val now = clock()
                val sort = countNotebooks(db)
                val values = ContentValues().apply {
                    put("name", trimmed)
                    put("created_at_ms", now)
                    put("sort_order", sort)
                }
                val id = db.insertOrThrow(VoxLocalDbHelper.TABLE_NOTE_NOTEBOOKS, null, values)
                val notebook = NoteNotebook(id, trimmed, now, sort)
                publish(db)
                notebook
            }
        }

    override suspend fun renameNotebook(id: Long, newName: String): NoteNotebook? =
        storageDispatchers.onIoSerialized {
            lock.withLock {
                val trimmed = newName.trim()
                if (trimmed.isEmpty()) return@withLock null
                val db = helper.writableDatabase
                val conflict = findNotebookByNameLocked(db, trimmed)
                if (conflict != null && conflict.id != id) return@withLock null
                val values = ContentValues().apply { put("name", trimmed) }
                val updated = db.update(
                    VoxLocalDbHelper.TABLE_NOTE_NOTEBOOKS,
                    values,
                    "id=?",
                    arrayOf(id.toString()),
                )
                if (updated == 0) return@withLock null
                publish(db)
                getNotebookLocked(db, id)
            }
        }

    override suspend fun deleteNotebook(id: Long): Boolean = storageDispatchers.onIoSerialized {
        lock.withLock {
            val db = helper.writableDatabase
            val deleted = db.delete(
                VoxLocalDbHelper.TABLE_NOTE_NOTEBOOKS,
                "id=?",
                arrayOf(id.toString()),
            )
            if (deleted > 0) publish(db)
            deleted > 0
        }
    }

    override suspend fun getOrCreateNotebook(name: String): NoteNotebook {
        findNotebookByName(name)?.let { return it }
        return createNotebook(name)
    }

    override suspend fun listNotes(filter: NoteListFilter): List<VoxNote> =
        storageDispatchers.onIo {
            lock.withLock {
                queryAllNotes(helper.readableDatabase)
                    .filter { matches(it, filter) }
                    .sortedByDescending { it.updatedAtMs }
            }
        }

    override suspend fun getNote(id: Long): VoxNote? = storageDispatchers.onIo {
        lock.withLock { getNoteLocked(helper.readableDatabase, id) }
    }

    override suspend fun findNoteByTitle(title: String): VoxNote? = storageDispatchers.onIo {
        lock.withLock {
            val key = title.trim()
            if (key.isEmpty()) return@withLock null
            val all = queryAllNotes(helper.readableDatabase)
            val exact = all.filter { it.title.equals(key, ignoreCase = true) }
            val matches = exact.ifEmpty {
                all.filter { it.title.contains(key, ignoreCase = true) }
            }
            matches.maxByOrNull { it.updatedAtMs }
        }
    }

    override suspend fun createNote(
        title: String,
        content: String?,
        notebookId: Long?,
        preserveOriginalText: Boolean,
    ): VoxNote = storageDispatchers.onIoSerialized {
        lock.withLock {
            val trimmed = title.trim()
            require(trimmed.isNotEmpty()) { "Note title must be non-empty" }
            val db = helper.writableDatabase
            val notebook = notebookId?.let { getNotebookLocked(db, it) }
            val now = clock()
            val values = ContentValues().apply {
                put("title", trimmed)
                put("content", content.orEmpty())
                if (notebook != null) put("notebook_id", notebook.id) else putNull("notebook_id")
                put("preserve_original_text", if (preserveOriginalText) 1 else 0)
                put("created_at_ms", now)
                put("updated_at_ms", now)
            }
            val id = db.insertOrThrow(VoxLocalDbHelper.TABLE_NOTES, null, values)
            publish(db)
            getNoteLocked(db, id)!!
        }
    }

    override suspend fun updateNote(id: Long, patch: NotePatch): VoxNote? =
        storageDispatchers.onIoSerialized {
            lock.withLock {
                val db = helper.writableDatabase
                getNoteLocked(db, id) ?: return@withLock null
                val now = clock()
                val values = ContentValues().apply {
                    put("updated_at_ms", now)
                    patch.title?.trim()?.takeIf { it.isNotEmpty() }?.let { put("title", it) }
                    patch.content?.let { opt ->
                        put("content", opt.value.orEmpty())
                    }
                    patch.notebook?.let { opt ->
                        if (opt.notebookId == null) {
                            putNull("notebook_id")
                        } else {
                            put("notebook_id", opt.notebookId)
                        }
                    }
                    patch.preserveOriginalText?.let { opt ->
                        put("preserve_original_text", if (opt.value) 1 else 0)
                    }
                }
                db.update(VoxLocalDbHelper.TABLE_NOTES, values, "id=?", arrayOf(id.toString()))
                publish(db)
                getNoteLocked(db, id)
            }
        }

    override suspend fun deleteNote(id: Long): Boolean = storageDispatchers.onIoSerialized {
        lock.withLock {
            val db = helper.writableDatabase
            val deleted = db.delete(
                VoxLocalDbHelper.TABLE_NOTES,
                "id=?",
                arrayOf(id.toString()),
            )
            if (deleted > 0) publish(db)
            deleted > 0
        }
    }

    override suspend fun searchNotes(query: String, notebookId: Long?): List<NoteSearchMatch> =
        storageDispatchers.onIo {
            lock.withLock {
                val q = query.trim()
                if (q.isEmpty()) return@withLock emptyList()
                queryAllNotes(helper.readableDatabase)
                    .asSequence()
                    .filter { notebookId == null || it.notebookId == notebookId }
                    .flatMap { note ->
                        val titleHit = if (note.title.contains(q, ignoreCase = true)) {
                            listOf(
                                NoteSearchMatch(
                                    noteId = note.id,
                                    noteTitle = note.title,
                                    paragraphIndex = 0,
                                    startOffset = 0,
                                    endOffset = 0,
                                    snippet = note.title,
                                ),
                            )
                        } else {
                            emptyList()
                        }
                        titleHit + NoteFragmentHelper.searchInContent(
                            content = note.content,
                            query = q,
                            noteId = note.id,
                            noteTitle = note.title,
                        )
                    }
                    .toList()
            }
        }

    override suspend fun searchInNote(noteId: Long, query: String): List<NoteSearchMatch> =
        storageDispatchers.onIo {
            lock.withLock {
                val note = getNoteLocked(helper.readableDatabase, noteId)
                    ?: return@withLock emptyList()
                NoteFragmentHelper.searchInContent(
                    content = note.content,
                    query = query,
                    noteId = note.id,
                    noteTitle = note.title,
                )
            }
        }

    private fun publish(db: SQLiteDatabase) {
        _notebooks.value = queryNotebooks(db)
        _notes.value = queryAllNotes(db)
    }

    private fun queryNotebooks(db: SQLiteDatabase): List<NoteNotebook> {
        val out = mutableListOf<NoteNotebook>()
        db.rawQuery(
            "SELECT * FROM ${VoxLocalDbHelper.TABLE_NOTE_NOTEBOOKS} ORDER BY sort_order ASC, id ASC",
            null,
        ).use { c ->
            while (c.moveToNext()) out += readNotebook(c)
        }
        return out
    }

    private fun queryAllNotes(db: SQLiteDatabase): List<VoxNote> {
        val sql = """
            SELECT n.*, nb.name AS notebook_name
            FROM ${VoxLocalDbHelper.TABLE_NOTES} n
            LEFT JOIN ${VoxLocalDbHelper.TABLE_NOTE_NOTEBOOKS} nb ON nb.id = n.notebook_id
            ORDER BY n.updated_at_ms DESC
        """.trimIndent()
        val out = mutableListOf<VoxNote>()
        db.rawQuery(sql, null).use { c ->
            while (c.moveToNext()) out += readNote(c)
        }
        return out
    }

    private fun getNoteLocked(db: SQLiteDatabase, id: Long): VoxNote? {
        val sql = """
            SELECT n.*, nb.name AS notebook_name
            FROM ${VoxLocalDbHelper.TABLE_NOTES} n
            LEFT JOIN ${VoxLocalDbHelper.TABLE_NOTE_NOTEBOOKS} nb ON nb.id = n.notebook_id
            WHERE n.id=?
        """.trimIndent()
        return db.rawQuery(sql, arrayOf(id.toString())).use { c ->
            if (c.moveToFirst()) readNote(c) else null
        }
    }

    private fun getNotebookLocked(db: SQLiteDatabase, id: Long): NoteNotebook? = db.rawQuery(
        "SELECT * FROM ${VoxLocalDbHelper.TABLE_NOTE_NOTEBOOKS} WHERE id=?",
        arrayOf(id.toString()),
    ).use { c -> if (c.moveToFirst()) readNotebook(c) else null }

    private fun findNotebookByNameLocked(db: SQLiteDatabase, name: String): NoteNotebook? =
        db.rawQuery(
            "SELECT * FROM ${VoxLocalDbHelper.TABLE_NOTE_NOTEBOOKS} WHERE name=? COLLATE NOCASE LIMIT 1",
            arrayOf(name),
        ).use { c -> if (c.moveToFirst()) readNotebook(c) else null }

    private fun countNotebooks(db: SQLiteDatabase): Int = db.rawQuery(
        "SELECT COUNT(*) FROM ${VoxLocalDbHelper.TABLE_NOTE_NOTEBOOKS}",
        null,
    ).use { c ->
        if (c.moveToFirst()) c.getInt(0) else 0
    }

    private fun readNotebook(c: Cursor): NoteNotebook = NoteNotebook(
        id = c.getLong(c.getColumnIndexOrThrow("id")),
        name = c.getString(c.getColumnIndexOrThrow("name")),
        createdAtMs = c.getLong(c.getColumnIndexOrThrow("created_at_ms")),
        sortOrder = c.getInt(c.getColumnIndexOrThrow("sort_order")),
    )

    private fun readNote(c: Cursor): VoxNote {
        val notebookIdIdx = c.getColumnIndexOrThrow("notebook_id")
        val notebookNameIdx = c.getColumnIndex("notebook_name")
        return VoxNote(
            id = c.getLong(c.getColumnIndexOrThrow("id")),
            title = c.getString(c.getColumnIndexOrThrow("title")),
            content = c.getStringOrNull(c.getColumnIndexOrThrow("content")).orEmpty(),
            notebookId = if (c.isNull(notebookIdIdx)) null else c.getLong(notebookIdIdx),
            notebookName = if (notebookNameIdx >= 0) c.getStringOrNull(notebookNameIdx) else null,
            preserveOriginalText = c.getInt(c.getColumnIndexOrThrow("preserve_original_text")) != 0,
            createdAtMs = c.getLong(c.getColumnIndexOrThrow("created_at_ms")),
            updatedAtMs = c.getLong(c.getColumnIndexOrThrow("updated_at_ms")),
        )
    }

    private fun matches(note: VoxNote, filter: NoteListFilter): Boolean {
        if (filter.unassignedOnly && note.notebookId != null) return false
        if (filter.notebookId != null && note.notebookId != filter.notebookId) return false
        val q = filter.query?.trim().orEmpty()
        if (q.isNotEmpty()) {
            val hay = listOfNotNull(note.title, note.content, note.notebookName)
                .joinToString(" ")
            if (!hay.contains(q, ignoreCase = true)) return false
        }
        return true
    }

    private fun Cursor.getStringOrNull(index: Int): String? =
        if (isNull(index)) null else getString(index)
}
