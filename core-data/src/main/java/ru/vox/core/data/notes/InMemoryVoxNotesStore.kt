package ru.vox.core.data.notes

import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import ru.vox.core.data.storage.StorageLoadState

/** Pure JVM store for unit tests (mirrors SQLite semantics). */
class InMemoryVoxNotesStore(private val clock: () -> Long = { System.currentTimeMillis() }) :
    VoxNotesStore {
    private val lock = ReentrantLock()
    private val notebookSeq = AtomicLong(1)
    private val noteSeq = AtomicLong(1)
    private val notebookMap = linkedMapOf<Long, NoteNotebook>()
    private val noteMap = linkedMapOf<Long, VoxNote>()

    private val _loadState = MutableStateFlow<StorageLoadState>(StorageLoadState.Ready)
    private val _notebooks = MutableStateFlow<List<NoteNotebook>>(emptyList())
    private val _notes = MutableStateFlow<List<VoxNote>>(emptyList())
    override val loadState: StateFlow<StorageLoadState> = _loadState.asStateFlow()
    override val notebooks: StateFlow<List<NoteNotebook>> = _notebooks.asStateFlow()
    override val notes: StateFlow<List<VoxNote>> = _notes.asStateFlow()

    override suspend fun load() {
        _loadState.value = StorageLoadState.Ready
    }

    override suspend fun listNotebooks(): List<NoteNotebook> = lock.withLock {
        notebookMap.values.sortedWith(compareBy({ it.sortOrder }, { it.id }))
    }

    override suspend fun getNotebook(id: Long): NoteNotebook? = lock.withLock { notebookMap[id] }

    override suspend fun findNotebookByName(name: String): NoteNotebook? = lock.withLock {
        val key = name.trim()
        if (key.isEmpty()) return null
        notebookMap.values.firstOrNull { it.name.equals(key, ignoreCase = true) }
    }

    override suspend fun createNotebook(name: String): NoteNotebook = lock.withLock {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Notebook name must be non-empty" }
        notebookMap.values.firstOrNull { it.name.equals(trimmed, ignoreCase = true) }?.let {
            return it
        }
        val now = clock()
        val notebook = NoteNotebook(
            id = notebookSeq.getAndIncrement(),
            name = trimmed,
            createdAtMs = now,
            sortOrder = notebookMap.size,
        )
        notebookMap[notebook.id] = notebook
        publishLocked()
        notebook
    }

    override suspend fun renameNotebook(id: Long, newName: String): NoteNotebook? = lock.withLock {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return null
        val existing = notebookMap[id] ?: return null
        if (notebookMap.values.any { it.id != id && it.name.equals(trimmed, ignoreCase = true) }) {
            return null
        }
        val updated = existing.copy(name = trimmed)
        notebookMap[id] = updated
        noteMap.replaceAll { _, note ->
            if (note.notebookId == id) note.copy(notebookName = trimmed) else note
        }
        publishLocked()
        updated
    }

    override suspend fun deleteNotebook(id: Long): Boolean = lock.withLock {
        if (notebookMap.remove(id) == null) return false
        noteMap.replaceAll { _, note ->
            if (note.notebookId == id) {
                note.copy(notebookId = null, notebookName = null, updatedAtMs = clock())
            } else {
                note
            }
        }
        publishLocked()
        true
    }

    override suspend fun getOrCreateNotebook(name: String): NoteNotebook {
        findNotebookByName(name)?.let { return it }
        return createNotebook(name)
    }

    override suspend fun listNotes(filter: NoteListFilter): List<VoxNote> = lock.withLock {
        noteMap.values
            .asSequence()
            .filter { matches(it, filter) }
            .sortedByDescending { it.updatedAtMs }
            .toList()
    }

    override suspend fun getNote(id: Long): VoxNote? = lock.withLock { noteMap[id] }

    override suspend fun findNoteByTitle(title: String): VoxNote? = lock.withLock {
        val key = title.trim()
        if (key.isEmpty()) return null
        val exact = noteMap.values.filter { it.title.equals(key, ignoreCase = true) }
        val matches = exact.ifEmpty {
            noteMap.values.filter { it.title.contains(key, ignoreCase = true) }
        }
        matches.maxByOrNull { it.updatedAtMs }
    }

    override suspend fun createNote(
        title: String,
        content: String?,
        notebookId: Long?,
        preserveOriginalText: Boolean,
    ): VoxNote = lock.withLock {
        val trimmed = title.trim()
        require(trimmed.isNotEmpty()) { "Note title must be non-empty" }
        val notebook = notebookId?.let { notebookMap[it] }
        val now = clock()
        val note = VoxNote(
            id = noteSeq.getAndIncrement(),
            title = trimmed,
            content = content.orEmpty(),
            notebookId = notebook?.id,
            notebookName = notebook?.name,
            preserveOriginalText = preserveOriginalText,
            createdAtMs = now,
            updatedAtMs = now,
        )
        noteMap[note.id] = note
        publishLocked()
        note
    }

    override suspend fun updateNote(id: Long, patch: NotePatch): VoxNote? = lock.withLock {
        val current = noteMap[id] ?: return null
        val notebook = when (val opt = patch.notebook) {
            null -> current.notebookId?.let { notebookMap[it] }
            else -> opt.notebookId?.let { notebookMap[it] }
        }
        val updated = current.copy(
            title = patch.title?.trim()?.takeIf { it.isNotEmpty() } ?: current.title,
            content = patch.content?.value ?: current.content,
            notebookId = when (patch.notebook) {
                null -> current.notebookId
                else -> patch.notebook.notebookId
            },
            notebookName = when (patch.notebook) {
                null -> current.notebookName
                else -> notebook?.name
            },
            preserveOriginalText = patch.preserveOriginalText?.value
                ?: current.preserveOriginalText,
            updatedAtMs = clock(),
        )
        noteMap[id] = updated
        publishLocked()
        updated
    }

    override suspend fun deleteNote(id: Long): Boolean = lock.withLock {
        if (noteMap.remove(id) == null) return false
        publishLocked()
        true
    }

    override suspend fun searchNotes(query: String, notebookId: Long?): List<NoteSearchMatch> =
        lock.withLock {
            val q = query.trim()
            if (q.isEmpty()) return emptyList()
            noteMap.values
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

    override suspend fun searchInNote(noteId: Long, query: String): List<NoteSearchMatch> =
        lock.withLock {
            val note = noteMap[noteId] ?: return emptyList()
            NoteFragmentHelper.searchInContent(
                content = note.content,
                query = query,
                noteId = note.id,
                noteTitle = note.title,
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

    private fun publishLocked() {
        _notebooks.value = notebookMap.values.sortedWith(compareBy({ it.sortOrder }, { it.id }))
        _notes.value = noteMap.values.sortedByDescending { it.updatedAtMs }
    }
}
