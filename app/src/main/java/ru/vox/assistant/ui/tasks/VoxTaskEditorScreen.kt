package ru.vox.assistant.ui.tasks

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.ZoneId
import kotlinx.coroutines.launch
import ru.vox.assistant.R
import ru.vox.assistant.VoxApp
import ru.vox.assistant.ui.components.VoxCompactListStyle
import ru.vox.assistant.ui.navigation.SettingsSubScreenScaffold
import ru.vox.assistant.ui.navigation.VoxNavigation
import ru.vox.core.data.tasks.OptionalLong
import ru.vox.core.data.tasks.OptionalProjectRef
import ru.vox.core.data.tasks.OptionalString
import ru.vox.core.data.tasks.TaskDateTimeParser
import ru.vox.core.data.tasks.TaskPatch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoxTaskEditorScreen(taskId: String?, onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as VoxApp
    val store = remember { app.voxTasksStore }
    val scope = rememberCoroutineScope()
    val projects by store.projects.collectAsState()
    val tasks by store.tasks.collectAsState()

    val isCreate = taskId.isNullOrBlank() || taskId == VoxNavigation.NEW_ITEM_ID
    val existing = if (isCreate) {
        null
    } else {
        taskId?.toLongOrNull()?.let { id -> tasks.firstOrNull { it.id == id } }
    }

    var fieldTitle by remember(existing?.id) { mutableStateOf(existing?.title.orEmpty()) }
    var fieldDescription by remember(existing?.id) {
        mutableStateOf(existing?.description.orEmpty())
    }
    var fieldProjectId by remember(existing?.id) { mutableStateOf(existing?.projectId) }
    var fieldStart by remember(existing?.id) {
        mutableStateOf(
            existing?.startTimeMs?.let { TasksListFormatting.formatEditable(it) }.orEmpty(),
        )
    }
    var fieldEnd by remember(existing?.id) {
        mutableStateOf(
            existing?.endTimeMs?.let { TasksListFormatting.formatEditable(it) }.orEmpty(),
        )
    }
    var fieldDeadline by remember(existing?.id) {
        mutableStateOf(
            existing?.deadlineMs?.let { TasksListFormatting.formatEditable(it) }.orEmpty(),
        )
    }
    var fieldCompleted by remember(existing?.id) {
        mutableStateOf(existing?.isCompleted == true)
    }
    var projectMenuExpanded by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf(false) }

    val screenTitle = if (isCreate) {
        stringResource(R.string.tasks_dialog_add_title)
    } else {
        stringResource(R.string.tasks_dialog_edit_title)
    }
    val selectedProjectName = fieldProjectId?.let { id ->
        projects.firstOrNull { it.id == id }?.name
    }.orEmpty().ifBlank { stringResource(R.string.tasks_project_none) }

    SettingsSubScreenScaffold(
        title = screenTitle,
        onBack = onBack,
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = VoxCompactListStyle.SCREEN_HORIZONTAL_DP.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = fieldTitle,
                onValueChange = { fieldTitle = it },
                label = { Text(stringResource(R.string.tasks_field_title)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics {
                        contentDescription = context.getString(R.string.tasks_field_title)
                    },
            )
            OutlinedTextField(
                value = fieldDescription,
                onValueChange = { fieldDescription = it },
                label = { Text(stringResource(R.string.tasks_field_description)) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 96.dp)
                    .semantics {
                        contentDescription = context.getString(R.string.tasks_field_description)
                    },
            )
            ExposedDropdownMenuBox(
                expanded = projectMenuExpanded,
                onExpandedChange = { projectMenuExpanded = it },
            ) {
                OutlinedTextField(
                    value = selectedProjectName,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text(stringResource(R.string.tasks_field_project)) },
                    trailingIcon = {
                        ExposedDropdownMenuDefaults.TrailingIcon(expanded = projectMenuExpanded)
                    },
                    modifier = Modifier
                        .menuAnchor()
                        .fillMaxWidth()
                        .semantics {
                            contentDescription = context.getString(R.string.tasks_field_project)
                        },
                )
                ExposedDropdownMenu(
                    expanded = projectMenuExpanded,
                    onDismissRequest = { projectMenuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.tasks_project_none)) },
                        onClick = {
                            fieldProjectId = null
                            projectMenuExpanded = false
                        },
                    )
                    projects.forEach { project ->
                        DropdownMenuItem(
                            text = { Text(project.name) },
                            onClick = {
                                fieldProjectId = project.id
                                projectMenuExpanded = false
                            },
                        )
                    }
                }
            }
            OutlinedTextField(
                value = fieldStart,
                onValueChange = { fieldStart = it },
                label = { Text(stringResource(R.string.tasks_field_start)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics {
                        contentDescription = context.getString(R.string.tasks_field_start_a11y)
                    },
            )
            OutlinedTextField(
                value = fieldEnd,
                onValueChange = { fieldEnd = it },
                label = { Text(stringResource(R.string.tasks_field_end)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics {
                        contentDescription = context.getString(R.string.tasks_field_end_a11y)
                    },
            )
            OutlinedTextField(
                value = fieldDeadline,
                onValueChange = { fieldDeadline = it },
                label = { Text(stringResource(R.string.tasks_field_deadline)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics {
                        contentDescription = context.getString(R.string.tasks_field_deadline_a11y)
                    },
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.semantics(mergeDescendants = true) {
                    contentDescription = context.getString(R.string.tasks_field_completed)
                },
            ) {
                Checkbox(
                    checked = fieldCompleted,
                    onCheckedChange = { fieldCompleted = it },
                )
                Text(
                    text = stringResource(R.string.tasks_field_completed),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            Button(
                onClick = {
                    val title = fieldTitle.trim()
                    if (title.isEmpty()) {
                        Toast.makeText(
                            context,
                            context.getString(R.string.tasks_title_required),
                            Toast.LENGTH_SHORT,
                        ).show()
                        return@Button
                    }
                    val zone = ZoneId.systemDefault()
                    val startMs = TaskDateTimeParser.parse(fieldStart, zone)
                    val endMs = TaskDateTimeParser.parse(fieldEnd, zone)
                    val deadlineMs = TaskDateTimeParser.parse(fieldDeadline, zone)
                    scope.launch {
                        if (isCreate) {
                            val created = store.createTask(
                                title = title,
                                description = fieldDescription,
                                projectId = fieldProjectId,
                                startTimeMs = startMs,
                                endTimeMs = endMs,
                                deadlineMs = deadlineMs,
                            )
                            if (fieldCompleted) store.setCompleted(created.id, true)
                            Toast.makeText(
                                context,
                                context.getString(R.string.tasks_announced_created, title),
                                Toast.LENGTH_SHORT,
                            ).show()
                        } else if (existing != null) {
                            store.updateTask(
                                existing.id,
                                TaskPatch(
                                    title = title,
                                    description = OptionalString(
                                        fieldDescription.trim().ifBlank { null },
                                    ),
                                    project = OptionalProjectRef(fieldProjectId),
                                    startTimeMs = OptionalLong(startMs),
                                    endTimeMs = OptionalLong(endMs),
                                    deadlineMs = OptionalLong(deadlineMs),
                                    isCompleted = fieldCompleted,
                                ),
                            )
                        }
                        onBack()
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.tasks_save))
            }

            if (!isCreate && existing != null) {
                OutlinedButton(
                    onClick = {
                        shareText(context, store.formatTaskShareText(existing))
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            contentDescription = context.getString(
                                R.string.tasks_share_a11y,
                                existing.title,
                            )
                        },
                ) {
                    Text(stringResource(R.string.tasks_share))
                }
                OutlinedButton(
                    onClick = { pendingDelete = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            contentDescription = context.getString(
                                R.string.tasks_delete_a11y,
                                existing.title,
                            )
                        },
                ) {
                    Text(stringResource(R.string.tasks_delete))
                }
            }
        }
    }

    if (pendingDelete && existing != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = false },
            title = { Text(stringResource(R.string.tasks_delete_confirm_title)) },
            text = {
                Text(stringResource(R.string.tasks_delete_confirm_body, existing.title))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            store.deleteTask(existing.id)
                            Toast.makeText(
                                context,
                                context.getString(
                                    R.string.tasks_announced_deleted,
                                    existing.title,
                                ),
                                Toast.LENGTH_SHORT,
                            ).show()
                            pendingDelete = false
                            onBack()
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
