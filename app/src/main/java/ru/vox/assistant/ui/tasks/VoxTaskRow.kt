package ru.vox.assistant.ui.tasks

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
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.vox.assistant.R
import ru.vox.assistant.ui.components.CompactActionIconButton
import ru.vox.assistant.ui.components.CompactDeleteIconButton
import ru.vox.assistant.ui.components.VoxCompactListStyle
import ru.vox.core.data.tasks.VoxTask

@Composable
fun VoxTaskRow(
    task: VoxTask,
    onOpen: () -> Unit,
    onToggleComplete: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val strings: (Int) -> String = { id -> context.getString(id) }
    val deleteLabel = stringResource(R.string.tasks_delete)
    val shareLabel = stringResource(R.string.tasks_share)
    val checkboxA11y = stringResource(R.string.tasks_checkbox_a11y, task.title)
    val stateDesc = if (task.isCompleted) {
        stringResource(R.string.tasks_state_completed)
    } else {
        stringResource(R.string.tasks_state_active)
    }
    val openA11y = TasksListFormatting.rowContentDescription(task, strings)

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
        Checkbox(
            checked = task.isCompleted,
            onCheckedChange = { onToggleComplete() },
            modifier = Modifier
                .defaultMinSize(
                    minWidth = VoxCompactListStyle.MIN_TOUCH_DP.dp,
                    minHeight = VoxCompactListStyle.MIN_TOUCH_DP.dp,
                )
                .semantics {
                    role = Role.Checkbox
                    contentDescription = checkboxA11y
                    stateDescription = stateDesc
                },
        )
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
                text = task.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val subtitle = TasksListFormatting.subtitle(task, strings)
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
            contentDescription = "$shareLabel ${task.title}",
            onClick = onShare,
        )
        CompactDeleteIconButton(
            itemLabel = task.title,
            onClick = onDelete,
            contentDescriptionPrefix = deleteLabel,
        )
    }
}
