package ru.vox.assistant.ui.tasks

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ru.vox.assistant.R
import ru.vox.assistant.VoxApp
import ru.vox.assistant.ui.components.VoxCompactListStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoxTaskDetailSheet(taskId: Long, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as VoxApp
    val store = remember { app.voxTasksStore }
    val scope = rememberCoroutineScope()
    val tasks by store.tasks.collectAsState()
    val projects by store.projects.collectAsState()
    val task = tasks.firstOrNull { it.id == taskId }

    if (task == null) {
        LaunchedEffect(taskId) { onDismiss() }
        return
    }

    var draft by remember(task.id) { mutableStateOf(VoxTaskDetailLogic.draftFrom(task)) }
    var menuOpen by remember { mutableStateOf(false) }
    var projectMenuOpen by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    fun persist(next: VoxTaskDetailLogic.Draft) {
        draft = next
        scope.launch {
            val latest = store.getTask(task.id) ?: return@launch
            val patch = VoxTaskDetailLogic.buildPatch(latest, next) ?: return@launch
            store.updateTask(task.id, patch)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.imePadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = VoxCompactListStyle.SCREEN_HORIZONTAL_DP.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val projectLabel = draft.projectId?.let { id ->
                    projects.firstOrNull { it.id == id }?.name
                } ?: stringResource(R.string.tasks_view_inbox)
                FilterChip(
                    selected = false,
                    onClick = { projectMenuOpen = true },
                    label = {
                        Text(
                            stringResource(R.string.tasks_detail_project_chip, projectLabel),
                        )
                    },
                    modifier = Modifier.semantics {
                        contentDescription = context.getString(
                            R.string.tasks_detail_project_a11y,
                            projectLabel,
                        )
                    },
                )
                DropdownMenu(
                    expanded = projectMenuOpen,
                    onDismissRequest = { projectMenuOpen = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.tasks_view_inbox)) },
                        onClick = {
                            persist(draft.copy(projectId = null))
                            projectMenuOpen = false
                        },
                    )
                    projects.forEach { project ->
                        DropdownMenuItem(
                            text = { Text(project.name) },
                            onClick = {
                                persist(draft.copy(projectId = project.id))
                                projectMenuOpen = false
                            },
                        )
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                IconButton(
                    onClick = { menuOpen = true },
                    modifier = Modifier.semantics {
                        contentDescription = context.getString(R.string.tasks_detail_menu_a11y)
                    },
                ) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = null)
                }
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.tasks_share)) },
                        onClick = {
                            menuOpen = false
                            scope.launch {
                                val latest = store.getTask(task.id) ?: task
                                shareText(context, store.formatTaskShareText(latest))
                            }
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.tasks_delete)) },
                        onClick = {
                            menuOpen = false
                            pendingDelete = true
                        },
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val stateDesc = if (draft.isCompleted) {
                    stringResource(R.string.tasks_state_completed)
                } else {
                    stringResource(R.string.tasks_state_active)
                }
                IconButton(
                    onClick = {
                        val next = draft.copy(isCompleted = !draft.isCompleted)
                        persist(next)
                        val msg = if (next.isCompleted) {
                            context.getString(R.string.tasks_announced_completed, draft.title)
                        } else {
                            context.getString(R.string.tasks_announced_active, draft.title)
                        }
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.semantics {
                        role = Role.Checkbox
                        contentDescription = context.getString(
                            R.string.tasks_checkbox_a11y,
                            draft.title,
                        )
                        stateDescription = stateDesc
                    },
                ) {
                    Icon(
                        imageVector = if (draft.isCompleted) {
                            Icons.Rounded.CheckCircle
                        } else {
                            Icons.Rounded.RadioButtonUnchecked
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                BasicTextField(
                    value = draft.title,
                    onValueChange = { persist(draft.copy(title = it)) },
                    modifier = Modifier
                        .weight(1f)
                        .semantics {
                            contentDescription = context.getString(R.string.tasks_field_title)
                        },
                    textStyle = MaterialTheme.typography.titleLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    singleLine = false,
                    maxLines = 3,
                )
            }

            OutlinedTextField(
                value = draft.startText,
                onValueChange = { persist(draft.copy(startText = it)) },
                label = { Text(stringResource(R.string.tasks_field_start)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics {
                        contentDescription = context.getString(R.string.tasks_field_start_a11y)
                    },
            )
            OutlinedTextField(
                value = draft.endText,
                onValueChange = { persist(draft.copy(endText = it)) },
                label = { Text(stringResource(R.string.tasks_field_end)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics {
                        contentDescription = context.getString(R.string.tasks_field_end_a11y)
                    },
            )
            OutlinedTextField(
                value = draft.deadlineText,
                onValueChange = { persist(draft.copy(deadlineText = it)) },
                label = { Text(stringResource(R.string.tasks_field_deadline)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics {
                        contentDescription = context.getString(R.string.tasks_field_deadline_a11y)
                    },
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = draft.showDescription,
                    onClick = { draft = draft.copy(showDescription = !draft.showDescription) },
                    label = { Text(stringResource(R.string.tasks_field_description)) },
                    modifier = Modifier.semantics {
                        contentDescription = context.getString(
                            R.string.tasks_quick_add_description_a11y,
                        )
                    },
                )
                FilterChip(
                    selected = false,
                    onClick = {
                        scope.launch {
                            val latest = store.getTask(task.id) ?: task
                            shareText(context, store.formatTaskShareText(latest))
                        }
                    },
                    label = { Text(stringResource(R.string.tasks_share)) },
                    modifier = Modifier.semantics {
                        contentDescription = context.getString(
                            R.string.tasks_share_a11y,
                            draft.title,
                        )
                    },
                )
                FilterChip(
                    selected = false,
                    onClick = { pendingDelete = true },
                    label = { Text(stringResource(R.string.tasks_delete)) },
                    modifier = Modifier.semantics {
                        contentDescription = context.getString(
                            R.string.tasks_delete_a11y,
                            draft.title,
                        )
                    },
                )
            }

            if (draft.showDescription) {
                OutlinedTextField(
                    value = draft.description,
                    onValueChange = { persist(draft.copy(description = it)) },
                    label = { Text(stringResource(R.string.tasks_field_description)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            contentDescription = context.getString(R.string.tasks_field_description)
                        },
                    minLines = 2,
                )
            }
        }
    }

    if (pendingDelete) {
        AlertDialog(
            onDismissRequest = { pendingDelete = false },
            title = { Text(stringResource(R.string.tasks_delete_confirm_title)) },
            text = {
                Text(stringResource(R.string.tasks_delete_confirm_body, draft.title))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            store.deleteTask(task.id)
                            Toast.makeText(
                                context,
                                context.getString(R.string.tasks_announced_deleted, draft.title),
                                Toast.LENGTH_SHORT,
                            ).show()
                            pendingDelete = false
                            onDismiss()
                        }
                    },
                ) {
                    Text(stringResource(R.string.tasks_delete_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = false }) {
                    Text(stringResource(R.string.tasks_cancel))
                }
            },
        )
    }
}

private fun shareText(context: android.content.Context, text: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
        putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.nav_tasks))
    }
    context.startActivity(
        Intent.createChooser(intent, context.getString(R.string.tasks_share)),
    )
}
