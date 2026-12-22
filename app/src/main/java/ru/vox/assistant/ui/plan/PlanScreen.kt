package ru.vox.assistant.ui.plan

import androidx.compose.foundation.background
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ru.vox.assistant.R
import ru.vox.assistant.VoxApp
import ru.vox.assistant.data.PlanTask
import ru.vox.assistant.data.PlanTaskStatus
import ru.vox.assistant.ui.assistant.AssistRuntime

@Composable
fun PlanScreen() {
    val context = LocalContext.current
    val app = context.applicationContext as VoxApp
    val plan = remember { app.planRepository }
    val tasks by plan.tasks.collectAsState()
    val agentSession = remember { AssistRuntime.agentSession ?: app.agentSession }
    val transparency = remember { AssistRuntime.actionTransparency ?: app.actionTransparency }

    var showEditor by remember { mutableStateOf<EditorMode?>(null) }
    var pendingDelete by remember { mutableStateOf<PlanTask?>(null) }

    val active = tasks.filter {
        it.status == PlanTaskStatus.PAUSED || it.status == PlanTaskStatus.IN_PROGRESS
    }.sortedByDescending { it.updatedAt }
    val future = tasks.filter { it.status == PlanTaskStatus.PLANNED }
        .sortedByDescending { it.updatedAt }
    val done = tasks.filter { it.status == PlanTaskStatus.COMPLETED }
        .sortedByDescending { it.updatedAt }
        .take(10)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = stringResource(R.string.plan_title),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.semantics { heading() },
        )

        Button(
            onClick = { showEditor = EditorMode.Add },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .semantics { contentDescription = "Добавить задачу в план" },
        ) {
            Text(stringResource(R.string.plan_add))
        }

        if (tasks.isEmpty()) {
            Text(
                text = stringResource(R.string.plan_empty),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.semantics {
                    contentDescription = "План пуст"
                },
            )
        }

        if (active.isNotEmpty()) {
            SectionTitle(stringResource(R.string.plan_section_active))
            active.forEach { task ->
                PlanTaskCard(
                    task = task,
                    onResume = {
                        val resume = transparency.prepareUiResume(task)
                        agentSession.submit(resume.agentText, planTaskId = resume.planTaskId)
                    },
                    onStop = if (task.status == PlanTaskStatus.IN_PROGRESS) {
                        {
                            transparency.pauseCurrentTask(cancel = true)
                        }
                    } else {
                        null
                    },
                    onEdit = { showEditor = EditorMode.Edit(task) },
                    onDelete = { pendingDelete = task },
                )
            }
        }

        if (future.isNotEmpty()) {
            SectionTitle(stringResource(R.string.plan_section_future))
            future.forEach { task ->
                PlanTaskCard(
                    task = task,
                    onResume = {
                        val resume = transparency.prepareUiResume(task)
                        agentSession.submit(resume.agentText, planTaskId = resume.planTaskId)
                    },
                    onStop = null,
                    onEdit = { showEditor = EditorMode.Edit(task) },
                    onDelete = { pendingDelete = task },
                )
            }
        }

        if (done.isNotEmpty()) {
            SectionTitle(stringResource(R.string.plan_section_done))
            done.forEach { task ->
                PlanTaskCard(
                    task = task,
                    onResume = null,
                    onStop = null,
                    onEdit = { showEditor = EditorMode.Edit(task) },
                    onDelete = { pendingDelete = task },
                )
            }
        }
    }

    when (val mode = showEditor) {
        is EditorMode.Add -> TaskEditorDialog(
            title = stringResource(R.string.plan_dialog_add_title),
            initialTitle = "",
            initialDetails = "",
            initialNote = "",
            onDismiss = { showEditor = null },
            onSave = { title, details, note ->
                plan.add(title = title, details = details, scheduledNote = note)
                showEditor = null
            },
        )
        is EditorMode.Edit -> TaskEditorDialog(
            title = stringResource(R.string.plan_dialog_edit_title),
            initialTitle = mode.task.title,
            initialDetails = mode.task.details,
            initialNote = mode.task.scheduledNote.orEmpty(),
            onDismiss = { showEditor = null },
            onSave = { title, details, note ->
                plan.edit(
                    idOrTitle = mode.task.id,
                    title = title,
                    details = details,
                    scheduledNote = note,
                )
                showEditor = null
            },
        )
        null -> Unit
    }

    pendingDelete?.let { task ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.plan_delete_confirm_title)) },
            text = {
                Text(stringResource(R.string.plan_delete_confirm_body, task.title))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        transparency.deletePlanTaskFromUi(task.id)
                        pendingDelete = null
                    },
                    modifier = Modifier.semantics {
                        contentDescription = "Подтвердить удаление задачи ${task.title}"
                    },
                ) {
                    Text(stringResource(R.string.plan_delete_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingDelete = null },
                    modifier = Modifier.semantics {
                        contentDescription = "Отменить удаление"
                    },
                ) {
                    Text(stringResource(R.string.plan_cancel))
                }
            },
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.semantics { heading() },
    )
}

@Composable
private fun PlanTaskCard(
    task: PlanTask,
    onResume: (() -> Unit)?,
    onStop: (() -> Unit)?,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val statusLabel = when (task.status) {
        PlanTaskStatus.PAUSED -> stringResource(R.string.plan_status_paused)
        PlanTaskStatus.IN_PROGRESS -> stringResource(R.string.plan_status_in_progress)
        PlanTaskStatus.PLANNED -> stringResource(R.string.plan_status_planned)
        PlanTaskStatus.COMPLETED -> stringResource(R.string.plan_status_completed)
    }
    val cardDesc = buildString {
        append(task.title)
        append(". ")
        append(statusLabel)
        append(". ")
        append(task.details)
        task.lastCompletedStep?.let {
            append(". Последний шаг: ")
            append(it)
        }
    }
    val showResume = onResume != null &&
        (task.status == PlanTaskStatus.PAUSED || task.status == PlanTaskStatus.PLANNED)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = cardDesc },
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = task.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = statusLabel,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = task.details,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            task.lastCompletedStep?.let { step ->
                Text(
                    text = stringResource(R.string.plan_last_step, step),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            task.scheduledNote?.takeIf { it.isNotBlank() }?.let { note ->
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // Primary action on its own row so Edit/Delete never compress to a sliver.
            if (showResume) {
                Button(
                    onClick = onResume!!,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .semantics {
                            contentDescription = "Продолжить задачу ${task.title}"
                        },
                ) {
                    Text(stringResource(R.string.plan_resume))
                }
            } else if (onStop != null) {
                Button(
                    onClick = onStop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .semantics {
                            contentDescription = "Остановить задачу ${task.title}"
                        },
                ) {
                    Text(stringResource(R.string.plan_pause))
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onEdit,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .semantics {
                            contentDescription = "Редактировать задачу ${task.title}"
                        },
                ) {
                    Text(stringResource(R.string.plan_edit))
                }
                OutlinedButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .semantics {
                            contentDescription = "Удалить задачу ${task.title}"
                        },
                ) {
                    Text(stringResource(R.string.plan_delete))
                }
            }
        }
    }
}

@Composable
private fun TaskEditorDialog(
    title: String,
    initialTitle: String,
    initialDetails: String,
    initialNote: String,
    onDismiss: () -> Unit,
    onSave: (title: String, details: String, note: String?) -> Unit,
) {
    var fieldTitle by remember { mutableStateOf(initialTitle) }
    var fieldDetails by remember { mutableStateOf(initialDetails) }
    var fieldNote by remember { mutableStateOf(initialNote) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = fieldTitle,
                    onValueChange = { fieldTitle = it },
                    label = { Text(stringResource(R.string.plan_field_title)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "Название задачи" },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = fieldDetails,
                    onValueChange = { fieldDetails = it },
                    label = { Text(stringResource(R.string.plan_field_details)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "Описание или инструкция задачи" },
                    minLines = 3,
                )
                OutlinedTextField(
                    value = fieldNote,
                    onValueChange = { fieldNote = it },
                    label = { Text(stringResource(R.string.plan_field_note)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "Пометка времени задачи" },
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (fieldTitle.isBlank() && fieldDetails.isBlank()) return@TextButton
                    onSave(
                        fieldTitle.ifBlank { fieldDetails.take(48) },
                        fieldDetails.ifBlank { fieldTitle },
                        fieldNote.trim().ifBlank { null },
                    )
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .semantics { contentDescription = "Сохранить задачу" },
            ) {
                Text(stringResource(R.string.plan_save))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .semantics { contentDescription = "Отменить редактирование задачи" },
            ) {
                Text(stringResource(R.string.plan_cancel))
            }
        },
    )
}

private sealed class EditorMode {
    data object Add : EditorMode()
    data class Edit(val task: PlanTask) : EditorMode()
}
