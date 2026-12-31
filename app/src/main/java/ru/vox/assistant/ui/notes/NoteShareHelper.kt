package ru.vox.assistant.ui.notes

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.vox.assistant.R
import ru.vox.core.data.notes.NoteTxtExporter
import ru.vox.core.data.notes.VoxNote

internal suspend fun shareNoteAsTxt(context: Context, note: VoxNote) {
    try {
        val uri = withContext(Dispatchers.IO) {
            val file = NoteTxtExporter.writeTxt(context.cacheDir, note)
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }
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
    } catch (cancelled: CancellationException) {
        throw cancelled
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
