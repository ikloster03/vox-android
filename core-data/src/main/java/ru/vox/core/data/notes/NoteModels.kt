package ru.vox.core.data.notes

data class NoteNotebook(
    val id: Long,
    val name: String,
    val createdAtMs: Long,
    val sortOrder: Int,
)

data class VoxNote(
    val id: Long,
    val title: String,
    val content: String = "",
    val notebookId: Long? = null,
    val notebookName: String? = null,
    val preserveOriginalText: Boolean = false,
    val createdAtMs: Long,
    val updatedAtMs: Long,
)

data class NoteListFilter(
    val notebookId: Long? = null,
    /** When true, only notes with no notebook. */
    val unassignedOnly: Boolean = false,
    val query: String? = null,
)

/** Optional field patch: omit = unchanged, set null = clear (where nullable). */
data class OptionalNoteString(val value: String?)
data class OptionalNotebookRef(val notebookId: Long?)
data class OptionalBool(val value: Boolean)

data class NotePatch(
    val title: String? = null,
    val content: OptionalNoteString? = null,
    val notebook: OptionalNotebookRef? = null,
    val preserveOriginalText: OptionalBool? = null,
)

data class NoteParagraph(
    /** 1-based paragraph index for voice UX. */
    val index: Int,
    val text: String,
    val startOffset: Int,
    val endOffset: Int,
)

data class NoteSearchMatch(
    val noteId: Long? = null,
    val noteTitle: String? = null,
    val paragraphIndex: Int,
    val startOffset: Int,
    val endOffset: Int,
    val snippet: String,
)
