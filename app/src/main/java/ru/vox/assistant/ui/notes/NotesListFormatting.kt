package ru.vox.assistant.ui.notes

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import ru.vox.core.data.notes.VoxNote

object NotesListFormatting {
    fun subtitle(note: VoxNote, notebookFallback: String): String {
        val notebook = note.notebookName?.takeIf { it.isNotBlank() } ?: notebookFallback
        val snippet = note.content
            .lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
            ?.take(48)
            .orEmpty()
        val date = formatShort(note.updatedAtMs)
        return listOfNotNull(
            notebook.takeIf { it.isNotBlank() },
            snippet.takeIf { it.isNotBlank() },
            date,
        ).joinToString(" · ")
    }

    fun rowContentDescription(note: VoxNote, notebookFallback: String): String {
        val meta = subtitle(note, notebookFallback)
        return if (meta.isBlank()) note.title else "${note.title}. $meta"
    }

    fun formatShort(ms: Long): String {
        val fmt = SimpleDateFormat("dd.MM HH:mm", Locale.getDefault())
        return fmt.format(Date(ms))
    }
}
