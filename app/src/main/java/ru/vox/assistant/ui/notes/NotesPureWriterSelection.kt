package ru.vox.assistant.ui.notes

import ru.vox.core.data.notes.NoteListFilter
import ru.vox.core.data.notes.NoteNotebook
import ru.vox.core.data.notes.VoxNote

enum class NotesDrawerSort {
    UpdatedNewest,
    TitleAsc,
}

sealed class NotesNotebookFilter {
    data object All : NotesNotebookFilter()
    data class Notebook(val id: Long) : NotesNotebookFilter()
}

object NotesPureWriterSelection {
    fun toListFilter(filter: NotesNotebookFilter, query: String? = null): NoteListFilter =
        when (filter) {
            NotesNotebookFilter.All -> NoteListFilter(query = query?.takeIf { it.isNotBlank() })
            is NotesNotebookFilter.Notebook -> NoteListFilter(
                notebookId = filter.id,
                query = query?.takeIf { it.isNotBlank() },
            )
        }

    fun filterNotes(
        notes: List<VoxNote>,
        filter: NotesNotebookFilter,
        query: String? = null,
    ): List<VoxNote> {
        val q = query?.trim()?.takeIf { it.isNotEmpty() }?.lowercase()
        return notes.asSequence()
            .filter { note ->
                when (filter) {
                    NotesNotebookFilter.All -> true
                    is NotesNotebookFilter.Notebook -> note.notebookId == filter.id
                }
            }
            .filter { note ->
                if (q == null) true
                else {
                    note.title.lowercase().contains(q) ||
                        note.content.lowercase().contains(q)
                }
            }
            .toList()
    }

    fun sortNotes(notes: List<VoxNote>, sort: NotesDrawerSort): List<VoxNote> =
        when (sort) {
            NotesDrawerSort.UpdatedNewest -> notes.sortedByDescending { it.updatedAtMs }
            NotesDrawerSort.TitleAsc -> notes.sortedWith(
                compareBy(String.CASE_INSENSITIVE_ORDER) { it.title },
            )
        }

    fun drawerNotes(
        notes: List<VoxNote>,
        filter: NotesNotebookFilter,
        query: String?,
        sort: NotesDrawerSort,
    ): List<VoxNote> = sortNotes(filterNotes(notes, filter, query), sort)

    /**
     * Prefer [lastOpenedId] when it still exists in [filtered], else most recently updated.
     */
    fun resolveActiveNoteId(
        filtered: List<VoxNote>,
        lastOpenedId: Long?,
    ): Long? {
        if (filtered.isEmpty()) return null
        if (lastOpenedId != null && filtered.any { it.id == lastOpenedId }) {
            return lastOpenedId
        }
        return filtered.maxByOrNull { it.updatedAtMs }?.id
    }

    fun notebookLabel(
        filter: NotesNotebookFilter,
        notebooks: List<NoteNotebook>,
        allLabel: String,
    ): String = when (filter) {
        NotesNotebookFilter.All -> allLabel
        is NotesNotebookFilter.Notebook ->
            notebooks.firstOrNull { it.id == filter.id }?.name ?: allLabel
    }

    fun noteCountForNotebook(notes: List<VoxNote>, notebookId: Long): Int =
        notes.count { it.notebookId == notebookId }

    fun bodyPreview(content: String, maxLines: Int = 2, maxChars: Int = 120): String {
        val lines = content.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .take(maxLines)
            .toList()
        if (lines.isEmpty()) return ""
        return lines.joinToString("\n").take(maxChars)
    }
}
