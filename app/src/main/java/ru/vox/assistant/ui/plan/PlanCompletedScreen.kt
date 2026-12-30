package ru.vox.assistant.ui.plan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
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
import ru.vox.assistant.ui.assistant.AssistRuntime
import ru.vox.assistant.ui.components.VoxCompactListStyle
import ru.vox.assistant.ui.navigation.SettingsSubScreenScaffold

@Composable
fun PlanCompletedScreen(
    onBack: () -> Unit,
    onOpenTask: (taskId: String) -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as VoxApp
    val plan = remember { app.planRepository }
    val tasks by plan.tasks.collectAsState()
    val transparency = remember { AssistRuntime.actionTransparency ?: app.actionTransparency }
    var pendingDelete by remember { mutableStateOf<PlanTask?>(null) }
    var actionError by remember { mutableStateOf<String?>(null) }
    var errorSeq by remember { mutableIntStateOf(0) }
    var mutationInFlight by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val done = remember(tasks) { PlanListFormatting.completedTasks(tasks) }

    SettingsSubScreenScaffold(
        title = stringResource(R.string.plan_section_done),
        onBack = onBack,
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(
                horizontal = VoxCompactListStyle.SCREEN_HORIZONTAL_DP.dp,
                vertical = 8.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(VoxCompactListStyle.ROW_SPACING_DP.dp),
        ) {
            actionError?.let { message ->
                item(key = "completed-error-$errorSeq") {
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
            if (done.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.plan_completed_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.semantics {
                            contentDescription = context.getString(R.string.plan_completed_empty)
                        },
                    )
                }
            } else {
                items(done, key = { it.id }) { task ->
                    PlanTaskRow(
                        task = task,
                        onOpen = { onOpenTask(task.id) },
                        onDelete = { pendingDelete = task },
                    )
                }
            }
        }
    }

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
                        -> {
                            actionError = context.getString(R.string.plan_delete_stale)
                            errorSeq += 1
                        }
                        else -> {
                            actionError = context.getString(R.string.plan_delete_persist_failed)
                            errorSeq += 1
                        }
                    }
                }
            },
        )
    }
}
