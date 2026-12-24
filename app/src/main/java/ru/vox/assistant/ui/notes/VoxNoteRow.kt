package ru.vox.assistant.ui.notes

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.vox.assistant.R
import ru.vox.assistant.ui.components.CompactActionIconButton
import ru.vox.assistant.ui.components.CompactDeleteIconButton
import ru.vox.assistant.ui.components.VoxCompactListStyle
import ru.vox.core.data.notes.VoxNote

@Composable
fun VoxNoteRow(
    note: VoxNote,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val deleteLabel = stringResource(R.string.notes_delete)
    val shareLabel = stringResource(R.string.notes_share)
    val noneNotebook = stringResource(R.string.notes_notebook_none)
    val openA11y = NotesListFormatting.rowContentDescription(note, noneNotebook)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = VoxCompactListStyle.MIN_TOUCH_DP.dp)
            .clip(RoundedCornerShape(12.dp))
            .padding(
                horizontal = VoxCompactListStyle.ROW_HORIZONTAL_DP.dp,
                vertical = VoxCompactListStyle.ROW_VERTICAL_DP.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onOpen)
                .semantics {
                    role = Role.Button
                    contentDescription = openA11y
                }
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = note.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val subtitle = NotesListFormatting.subtitle(note, noneNotebook)
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(modifier = Modifier.width(4.dp))
        CompactActionIconButton(
            icon = Icons.Rounded.Share,
            contentDescription = context.getString(R.string.notes_share_a11y, note.title),
            onClick = onShare,
        )
        CompactDeleteIconButton(
            itemLabel = note.title,
            onClick = onDelete,
            contentDescriptionPrefix = deleteLabel,
        )
    }
}
