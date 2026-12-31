package ru.vox.assistant.ui.plan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
import ru.vox.assistant.data.PlanLoadHealth
import ru.vox.assistant.data.PlanMutationResult
import ru.vox.assistant.data.PlanTask
import ru.vox.assistant.ui.assistant.AssistRuntime
import ru.vox.assistant.ui.assistant.PlanTargetSpeech
import ru.vox.assistant.ui.components.CompactNavLinkRow
import ru.vox.assistant.ui.components.VoxAbovePillFab
import ru.vox.assistant.ui.components.VoxCompactListStyle
import ru.vox.assistant.ui.components.VoxQuickAddChip
import ru.vox.assistant.ui.components.VoxQuickAddLogic
import ru.vox.assistant.ui.components.VoxQuickAddSheet
import ru.vox.assistant.ui.navigation.SettingsSubScreenScaffold

@Composable
fun PlanScreen(
    onBack: () -> Unit,
    onOpenTask: (taskId: String) -> Unit,
    onOpenCompleted: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as VoxApp
    val plan = remember { app.planRepository }
    val tasks by plan.tasks.collectAsState()
    val agentSession = remember { AssistRuntime.agentSession ?: app.agentSession }
    val transparency = remember { AssistRuntime.actionTransparency ?: app.actionTransparency }

    var pendingDelete by remember { mutableStateOf<PlanTask?>(null) }
    var showQuickAdd by remember { mutableStateOf(false) }
    var quickAdd by remember { mutableStateOf(VoxQuickAddLogic.PlanQuickAddDraft()) }
    var actionError by remember { mutableStateOf<String?>(null) }
    var errorSeq by remember { mutableIntStateOf(0) }
    var sheetError by remember { mutableStateOf<String?>(null) }
    var sheetErrorSeq by remember { mutableIntStateOf(0) }
    var mutationInFlight by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val health by plan.loadHealth.collectAsState()
    val runSnapshot by transparency.tracker.snapshot.collectAsState()
    val liveRunningId = PlanRunActions.liveRunningTaskId(runSnapshot)

    LaunchedEffect(health) {
        if (health is PlanLoadHealth.IoError) {
            withContext(Dispatchers.IO) {
                plan.retryLoadIfIoError()
            }
        }
    }

    fun announce(message: String) {
        actionError = message
        errorSeq += 1
    }

    val open = remember(tasks) { PlanListFormatting.openTasks(tasks) }
    val doneCount = remember(tasks) { PlanListFormatting.completedTasks(tasks).size }
    val healthMessage = when (val h = health) {
        PlanLoadHealth.Loading -> context.getString(R.string.plan_load_loading)
        PlanLoadHealth.Ok -> null
        PlanLoadHealth.RestoredFromBackup -> context.getString(R.string.plan_restored_from_backup)
        PlanLoadHealth.Unrecoverable -> context.getString(R.string.plan_load_unrecoverable)
        is PlanLoadHealth.IoError -> context.getString(R.string.plan_load_io_error)
    }
    val showRetry = health is PlanLoadHealth.IoError

    SettingsSubScreenScaffold(
        title = stringResource(R.string.plan_title),
        onBack = onBack,
    ) { scaffoldPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(scaffoldPadding)
                .navigationBarsPadding(),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = VoxCompactListStyle.SCREEN_HORIZONTAL_DP.dp,
                    end = VoxCompactListStyle.SCREEN_HORIZONTAL_DP.dp,
                    top = 8.dp,
                    bottom = VoxCompactListStyle.LIST_FAB_CLEARANCE_DP.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(VoxCompactListStyle.ROW_SPACING_DP.dp),
            ) {
                val banner = if (showQuickAdd) null else (actionError ?: healthMessage)
                if (banner != null) {
                    item(key = "plan-banner-$errorSeq") {
                        Column {
                            Text(
                                text = banner,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (health is PlanLoadHealth.Loading) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.error
                                },
                                modifier = Modifier.semantics {
                                    contentDescription = banner
                                    liveRegion = if (health is PlanLoadHealth.Loading) {
                                        LiveRegionMode.Polite
                                    } else {
                                        LiveRegionMode.Assertive
                                    }
                                },
                            )
                            if (showRetry) {
                                val retry = stringResource(R.string.plan_retry)
                                TextButton(
                                    onClick = {
                                        scope.launch {
                                            withContext(Dispatchers.IO) {
                                                plan.retryLoadIfIoError()
                                            }
                                        }
                                    },
                                    modifier = Modifier.semantics {
                                        contentDescription = retry
                                    },
                                ) {
                                    Text(retry)
                                }
                            }
                        }
                    }
                }

                if (open.isEmpty()) {
                    item {
                        Text(
                            text = stringResource(R.string.plan_empty),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.semantics {
                                contentDescription = context.getString(R.string.plan_empty)
                            },
                        )
                    }
                } else {
                    items(open, key = { it.id }) { task ->
                        val canResume = PlanRunActions.canResume(task, liveRunningId)
                        val canStop = PlanRunActions.canStop(task, liveRunningId)
                        PlanTaskRow(
                            task = task,
                            onOpen = { onOpenTask(task.id) },
                            onDelete = { pendingDelete = task },
                            onResume = if (canResume) {
                                {
                                    val resume = transparency.prepareUiResume(task)
                                    agentSession.submit(
                                        resume.agentText,
                                        planTaskId = resume.planTaskId,
                                    )
                                }
                            } else {
                                null
                            },
                            onStop = if (canStop) {
                                { transparency.pauseCurrentTask(cancel = true) }
                            } else {
                                null
                            },
                        )
                    }
                }

                if (doneCount > 0) {
                    item {
                        CompactNavLinkRow(
                            title = stringResource(R.string.plan_section_done),
                            count = doneCount,
                            onClick = onOpenCompleted,
                            contentDescription = stringResource(
                                R.string.plan_completed_link_a11y,
                                doneCount,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp),
                        )
                    }
                }
            }

            VoxAbovePillFab(
                onClick = {
                    quickAdd = VoxQuickAddLogic.PlanQuickAddDraft()
                    showQuickAdd = true
                },
                contentDescription = stringResource(R.string.plan_add_fab_a11y),
                modifier = Modifier.align(Alignment.BottomEnd),
            )
        }
    }

    VoxQuickAddSheet(
        visible = showQuickAdd,
        onDismiss = {
            showQuickAdd = false
            sheetError = null
            quickAdd = VoxQuickAddLogic.PlanQuickAddDraft()
        },
        primaryText = quickAdd.title,
        onPrimaryTextChange = { quickAdd = quickAdd.copy(title = it) },
        placeholder = stringResource(R.string.plan_quick_add_placeholder),
        primaryFieldContentDescription = stringResource(R.string.plan_field_title),
        errorText = sheetError,
        errorAnnounceSeq = sheetErrorSeq,
        onSubmit = {
            if (mutationInFlight) return@VoxQuickAddSheet
            val payload = VoxQuickAddLogic.buildPlanPayload(quickAdd) ?: return@VoxQuickAddSheet
            mutationInFlight = true
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    plan.add(
                        title = payload.title,
                        details = payload.details,
                        scheduledNote = payload.scheduledNote,
                    )
                }
                mutationInFlight = false
                when (result) {
                    is PlanMutationResult.Ok -> {
                        sheetError = null
                        actionError = null
                        showQuickAdd = false
                        quickAdd = VoxQuickAddLogic.PlanQuickAddDraft()
                    }
                    else -> {
                        sheetError = context.getString(R.string.plan_persist_failed)
                        sheetErrorSeq += 1
                    }
                }
            }
        },
        submitContentDescription = stringResource(R.string.plan_quick_add_submit_a11y),
        chips = listOf(
            VoxQuickAddChip(
                id = VoxQuickAddLogic.CHIP_DETAILS,
                label = stringResource(R.string.plan_quick_add_details_chip),
                contentDescription = stringResource(R.string.plan_field_details),
                selected = quickAdd.showDetails,
                onClick = {
                    quickAdd = quickAdd.copy(showDetails = !quickAdd.showDetails)
                },
            ),
            VoxQuickAddChip(
                id = VoxQuickAddLogic.CHIP_NOTE,
                label = stringResource(R.string.plan_quick_add_note_chip),
                contentDescription = stringResource(R.string.plan_field_note),
                selected = quickAdd.showNote,
                onClick = { quickAdd = quickAdd.copy(showNote = !quickAdd.showNote) },
            ),
        ),
        secondaryContent = {
            if (quickAdd.showDetails) {
                OutlinedTextField(
                    value = quickAdd.details,
                    onValueChange = { quickAdd = quickAdd.copy(details = it) },
                    label = { Text(stringResource(R.string.plan_field_details)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            contentDescription = context.getString(R.string.plan_field_details)
                        },
                )
            }
            if (quickAdd.showNote) {
                OutlinedTextField(
                    value = quickAdd.scheduledNote,
                    onValueChange = { quickAdd = quickAdd.copy(scheduledNote = it) },
                    label = { Text(stringResource(R.string.plan_field_note)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            contentDescription = context.getString(R.string.plan_field_note)
                        },
                )
            }
        },
    )

    pendingDelete?.let { task ->
        val consent = ru.vox.assistant.data.PlanConsentSnapshot.of(task)
        PlanDeleteConfirmDialog(
            task = task,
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
                        is PlanMutationResult.Ok -> actionError = null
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

@Composable
internal fun PlanDeleteConfirmDialog(
    task: PlanTask,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val label = PlanTargetSpeech.deletionLabel(task)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.plan_delete_confirm_title)) },
        text = {
            Text(stringResource(R.string.plan_delete_confirm_body, label))
        },
        confirmButton = {
            val confirmA11y = "${stringResource(R.string.plan_delete_confirm)} $label"
            TextButton(
                onClick = onConfirm,
                modifier = Modifier.semantics {
                    contentDescription = confirmA11y
                },
            ) {
                Text(stringResource(R.string.plan_delete_confirm))
            }
        },
        dismissButton = {
            val cancelA11y = stringResource(R.string.plan_cancel)
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.semantics {
                    contentDescription = cancelA11y
                },
            ) {
                Text(stringResource(R.string.plan_cancel))
            }
        },
    )
}
