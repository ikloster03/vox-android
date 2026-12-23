package ru.vox.core.data.notes

import java.io.File

/**
 * Writes a sanitized `<title>.txt` into [cacheDir]/shared_notes/` for FileProvider sharing.
 * Pure JVM-friendly (no Android APIs) so unit tests can run without Robolectric.
 */
object NoteTxtExporter {
    const val SHARED_SUBDIR = "shared_notes"

    fun sanitizeFileName(title: String): String {
        val base = title.trim().ifBlank { "note" }
            .replace(Regex("""[\\/:*?"<>|\u0000-\u001F]"""), "_")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(80)
            .ifBlank { "note" }
        return if (base.endsWith(".txt", ignoreCase = true)) base else "$base.txt"
    }

    fun sharedDir(cacheDir: File): File =
        File(cacheDir, SHARED_SUBDIR).also { it.mkdirs() }

    fun writeTxt(cacheDir: File, note: VoxNote): File {
        val dir = sharedDir(cacheDir)
        val file = File(dir, sanitizeFileName(note.title))
        val body = buildString {
            append(note.title.trim())
            append("\n\n")
            append(note.content)
            if (!note.content.endsWith("\n")) append('\n')
        }
        file.writeText(body, Charsets.UTF_8)
        return file
    }

    fun formatPlainText(note: VoxNote): String = buildString {
        append(note.title.trim())
        if (note.notebookName != null) {
            append("\n")
            append("Notebook: ")
            append(note.notebookName)
        }
        append("\n\n")
        append(note.content)
    }
}
