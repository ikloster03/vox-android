package ru.vox.assistant.ui.settings.explorer

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import ru.vox.assistant.R

internal fun shareExplorerBatchReport(context: Context, file: File) {
    try {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(
                Intent.EXTRA_SUBJECT,
                context.getString(R.string.settings_app_explorer_batch_share_subject),
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(
            Intent.createChooser(
                intent,
                context.getString(R.string.settings_app_explorer_batch_share),
            ),
        )
    } catch (_: Exception) {
        val text = runCatching { file.readText() }.getOrDefault("")
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            putExtra(
                Intent.EXTRA_SUBJECT,
                context.getString(R.string.settings_app_explorer_batch_share_subject),
            )
        }
        context.startActivity(
            Intent.createChooser(
                intent,
                context.getString(R.string.settings_app_explorer_batch_share),
            ),
        )
    }
}
