package ru.vox.assistant.ui.plan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.vox.assistant.R
import ru.vox.assistant.VoxApp
import ru.vox.assistant.data.PlanMutationResult
import ru.vox.assistant.data.PlanTask
import ru.vox.assistant.data.PlanTaskStatus
import ru.vox.assistant.ui.assistant.AssistRuntime
import ru.vox.assistant.ui.components.VoxCompactListStyle
import ru.vox.assistant.ui.navigation.SettingsSubScreenScaffold
import ru.vox.assistant.ui.navigation.VoxNavigation

@Composable
fun PlanTaskEditorScreen(
    taskId: String?,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as VoxApp
    val plan = remember { app.planRepository }
    val tasks by plan.tasks.collectAsState()
    val agentSession = remember { AssistRuntime.agentSession ?: app.agentSession }
    val transparency = remember { AssistRuntime.actionTransparency ?: app.actionTransparency }
    val runSnapshot by transparency.tracker.snapshot.collectAsState()
    val liveRunningId = PlanRunActions.liveRunningTaskId(runSnapshot)

    val isCreate = taskId.isNullOrBlank() || taskId == VoxNavigation.NEW_ITEM_ID
    val existing: PlanTask? = if (isCreate) null else tasks.firstOrNull { it.id == taskId }

    var fieldTitle by remember(existing?.id) {
        mutableStateOf(existing?.title.orEmpty())
    }
    var fieldDetails by remember(existing?.id) {
        mutableStateOf(existing?.details.orEmpty())
    }
    var fieldNote by remember(existing?.id) {
        mutableStateOf(existing?.scheduledNote.orEmpty())
    }
    var pendingDelete by remember { mutableStateOf<PlanTask?>(null) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var errorSeq by remember { mutableIntStateOf(0) }
    var mutationInFlight by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun announce(message: String) {
        saveError = message
        errorSeq += 1
    }

    val screenTitle = if (isCreate) {
        stringResource(R.string.plan_dialog_add_title)
    } else {
        stringResource(R.string.plan_dialog_edit_title)
    }
    val strings: (Int) -> String = { id -> context.getString(id) }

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
            if (!isCreate && existing != null) {
                Text(
                    text = PlanListFormatting.subtitle(existing, strings),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.semantics {
                        contentDescription = PlanListFormatting.subtitle(existing, strings)
                    },
                )
                existing.lastCompletedStep?.takeIf { it.isNotBlank() }?.let { step ->
                    Text(
                        text = stringResource(R.string.plan_last_step, step),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            OutlinedTextField(
                value = fieldTitle,
                onValueChange = { fieldTitle = it },
                label = { Text(stringResource(R.string.plan_field_title)) },
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = context.getString(R.string.plan_field_title) },
                singleLine = true,
            )
            OutlinedTextField(
                value = fieldDetails,
                onValueChange = { fieldDetails = it },
                label = { Text(stringResource(R.string.plan_field_details)) },
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = context.getString(R.string.plan_field_details) },
                minLines = 4,
            )
            OutlinedTextField(
                value = fieldNote,
                onValueChange = { fieldNote = it },
                label = { Text(stringResource(R.string.plan_field_note)) },
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = context.getString(R.string.plan_field_note) },
                singleLine = true,
            )

            saveError?.let { message ->
                androidx.compose.runtime.key(errorSeq) {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics {
                            contentDescription = message
                            liveRegion = LiveRegionMode.Assertive
                        },
                    )
                }
            }

            Button(
                onClick = {
                    if (mutationInFlight) return@Button
                    if (fieldTitle.isBlank() && fieldDetails.isBlank()) return@Button
                    val title = fieldTitle.ifBlank { fieldDetails.take(48) }
                    val details = fieldDetails.ifBlank { fieldTitle }
                    val note = fieldNote.trim().ifBlank { null }
                    mutationInFlight = true
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            if (isCreate) {
                                plan.add(title = title, details = details, scheduledNote = note)
                            } else if (existing != null) {
                                plan.edit(
                                    id = existing.id,
                                    title = title,
                                    details = details,
                                    scheduledNote = note,
                                )
                            } else {
                                PlanMutationResult.NotFound
                            }
                        }
                        mutationInFlight = false
                        when (result) {
                            is PlanMutationResult.Ok -> {
                                saveError = null
                                onBack()
                            }
                            else -> announce(context.getString(R.string.plan_persist_failed))
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .semantics { contentDescription = context.getString(R.string.plan_save) },
            ) {
                Text(stringResource(R.string.plan_save))
            }

            if (!isCreate && existing != null) {
                val canResume = PlanRunActions.canResume(existing, liveRunningId)
                val canStop = PlanRunActions.canStop(existing, liveRunningId)
                if (canResume) {
                    Button(
                        onClick = {
                            val resume = transparency.prepareUiResume(existing)
                            agentSession.submit(resume.agentText, planTaskId = resume.planTaskId)
                            onBack()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .semantics {
                                contentDescription =
                                    "${context.getString(R.string.plan_resume)} ${existing.title}"
                            },
                    ) {
                        Text(stringResource(R.string.plan_resume))
                    }
                } else if (canStop) {
                    Button(
                        onClick = {
                            transparency.pauseCurrentTask(cancel = true)
                            onBack()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .semantics {
                                contentDescription =
                                    "${context.getString(R.string.plan_pause)} ${existing.title}"
                            },
                    ) {
                        Text(stringResource(R.string.plan_pause))
                    }
                }

                OutlinedButton(
                    onClick = { pendingDelete = existing },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .semantics {
                            contentDescription =
                                "${context.getString(R.string.plan_delete)} ${existing.title}"
                        },
                ) {
                    Text(stringResource(R.string.plan_delete))
                }
            }
        }
    }

    pendingDelete?.let { captured ->
        val consent = ru.vox.assistant.data.PlanConsentSnapshot.of(captured)
        PlanDeleteConfirmDialog(
            task = captured,
            onDismiss = { pendingDelete = null },
            onConfirm = {
                if (mutationInFlight) return@PlanDeleteConfirmDialog
                mutationInFlight = true
                scope.launch {
                    val deleted = withContext(Dispatchers.IO) {
                        transparency.deletePlanTaskFromUi(consent.id, consent)
                    }
                    mutationInFlight = false
                    pendingDelete = null
                    when (deleted) {
                        is PlanMutationResult.Ok -> onBack()
                        PlanMutationResult.Stale,
                        PlanMutationResult.NotFound,
                        -> announce(context.getString(R.string.plan_delete_stale))
                        else -> announce(context.getString(R.string.plan_delete_persist_failed))
                    }
                }
            },
        )
    }
}
