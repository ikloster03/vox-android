package ru.vox.assistant.ui.notes

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import ru.vox.assistant.R
import ru.vox.core.data.notes.NoteTxtExporter
import ru.vox.core.data.notes.VoxNote

internal fun shareNoteAsTxt(context: Context, note: VoxNote) {
    try {
        val file = NoteTxtExporter.writeTxt(context.cacheDir, note)
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, NoteTxtExporter.formatPlainText(note))
            putExtra(Intent.EXTRA_SUBJECT, note.title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(
            Intent.createChooser(intent, context.getString(R.string.notes_share)),
        )
    } catch (_: Exception) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, NoteTxtExporter.formatPlainText(note))
            putExtra(Intent.EXTRA_SUBJECT, note.title)
        }
        context.startActivity(
            Intent.createChooser(intent, context.getString(R.string.notes_share)),
        )
    }
}
