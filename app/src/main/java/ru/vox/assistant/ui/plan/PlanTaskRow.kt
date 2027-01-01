package ru.vox.assistant.ui.plan

import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import ru.vox.assistant.R
import ru.vox.assistant.data.PlanTask
import ru.vox.assistant.data.PlanTaskStatus
import ru.vox.assistant.ui.components.CompactActionIconButton
import ru.vox.assistant.ui.components.CompactDeleteIconButton
import ru.vox.assistant.ui.components.CompactListRow

@Composable
fun PlanTaskRow(
    task: PlanTask,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    onResume: (() -> Unit)? = null,
    onStop: (() -> Unit)? = null,
) {
    val showResume = onResume != null &&
        (
            task.status == PlanTaskStatus.PAUSED ||
                task.status == PlanTaskStatus.PLANNED ||
                task.status == PlanTaskStatus.IN_PROGRESS
            )
    val showStop = onStop != null && task.status == PlanTaskStatus.IN_PROGRESS
    val context = LocalContext.current
    val strings: (Int) -> String = { id -> context.getString(id) }
    val resumeLabel = stringResource(R.string.plan_resume)
    val pauseLabel = stringResource(R.string.plan_pause)
    val deleteLabel = stringResource(R.string.plan_delete)

    CompactListRow(
        title = task.title,
        subtitle = PlanListFormatting.subtitle(task, strings),
        onClick = onOpen,
        rowContentDescription = PlanListFormatting.rowContentDescription(task, strings),
        modifier = modifier,
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (showResume) {
                    CompactActionIconButton(
                        icon = Icons.Rounded.PlayArrow,
                        contentDescription = "$resumeLabel ${task.title}",
                        onClick = onResume!!,
                    )
                } else if (showStop) {
                    CompactActionIconButton(
                        icon = Icons.Rounded.Stop,
                        contentDescription = "$pauseLabel ${task.title}",
                        onClick = onStop!!,
                    )
                }
                CompactDeleteIconButton(
                    itemLabel = task.title,
                    onClick = onDelete,
                    contentDescriptionPrefix = deleteLabel,
                )
            }
        },
    )
}
