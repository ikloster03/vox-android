package ru.vox.assistant.ui.settings.explorer

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.vox.assistant.R
import ru.vox.assistant.VoxApp
import ru.vox.assistant.data.defaultapps.DefaultAppCategory
import ru.vox.assistant.data.defaultapps.DefaultAppCategoryGroup
import ru.vox.assistant.data.scenarios.BuiltinScenarioPacks
import ru.vox.assistant.data.scenarios.Scenario
import ru.vox.assistant.data.scenarios.ScenarioBatchCopy
import ru.vox.assistant.data.scenarios.ScenarioBatchFactory
import ru.vox.assistant.data.scenarios.ScenarioCleanupStatus
import ru.vox.assistant.data.scenarios.ScenarioDeleteSafety
import ru.vox.assistant.data.scenarios.ScenarioQueueBuilder
import ru.vox.assistant.data.scenarios.ScenarioResult
import ru.vox.assistant.data.scenarios.ScenarioRunStatus
import ru.vox.assistant.ui.components.CompactActionIconButton
import ru.vox.assistant.ui.components.CompactDeleteIconButton
import ru.vox.assistant.ui.components.CompactListRow
import ru.vox.assistant.ui.components.VoxAbovePillFab
import ru.vox.assistant.ui.components.VoxCompactListStyle
import ru.vox.assistant.ui.components.VoxQuickAddChip
import ru.vox.assistant.ui.components.VoxQuickAddSheet
import ru.vox.assistant.ui.settings.SettingsChrome
import ru.vox.core.data.scenarios.ScenarioType
import ru.vox.core.data.storage.StorageLoadState
import ru.vox.feature.a11y.VoxAccessibilityService

@Suppress("LongMethod", "CyclomaticComplexMethod")
@Composable
fun ScenariosTabContent(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val app = remember { context.applicationContext as VoxApp }
    val registry = remember { app.scenarioRegistry }
    val batch = remember { app.scenarioBatchSession }
    val scope = rememberCoroutineScope()
    val scenarios by registry.scenarios.collectAsState()
    val batchState by batch.state.collectAsState()
    val localeIsRu = context.resources.configuration.locales[0]
        .language.startsWith("ru", ignoreCase = true)
    val selections = remember(batchState.running) { ScenarioBatchFactory.selections(app) }
    val results = remember(batchState.results) { batchState.results.associateBy { it.scenarioId } }

    var editId by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<Scenario?>(null) }
    var showQuickAdd by remember { mutableStateOf(false) }
    var quickTitle by remember { mutableStateOf("") }
    var quickPrompt by remember { mutableStateOf("") }
    var quickCategory by remember { mutableStateOf(DefaultAppCategory.CLOCKS.id) }
    var notice by remember { mutableStateOf<Int?>(null) }
    var runConfirm by remember {
        mutableStateOf<Pair<ScenarioQueueBuilder.Result, ScenarioDeleteSafety.ArtifactPlan>?>(null)
    }

    LaunchedEffect(batchState.running) {
        if (batchState.running) {
            showQuickAdd = false
            editId = null
        }
    }

    LaunchedEffect(app) {
        withContext(Dispatchers.IO) {
            if (app.scenarioStore.loadState.value !is StorageLoadState.Ready) {
                app.scenarioStore.load()
            }
            registry.refresh()
        }
    }

    fun categoryLabel(category: DefaultAppCategory): String {
        val name = context.getString(category.labelRes)
        val appLabel = selections[category]?.appLabel?.takeIf { it.isNotBlank() }
        return if (appLabel != null) "$name · $appLabel" else name
    }

    fun startRun(queue: ScenarioQueueBuilder.Result, confirmed: Boolean) {
        if (!batch.start(confirmedQueue = queue, userConfirmedDeletes = confirmed)) {
            notice = R.string.settings_scenarios_busy
        }
    }

    fun requestRun(categoryFilter: String? = null, scenarioId: String? = null) {
        if (batchState.running) return
        if (VoxAccessibilityService.instance == null) {
            notice = R.string.settings_app_explorer_a11y_needed
            return
        }
        scope.launch {
            val queue = withContext(Dispatchers.IO) {
                if (app.scenarioStore.loadState.value !is StorageLoadState.Ready) {
                    app.scenarioStore.load()
                }
                registry.refresh()
                ScenarioBatchFactory.buildQueue(app, categoryFilter, scenarioId)
            }
            if (queue.items.isEmpty()) {
                notice = R.string.settings_scenarios_empty_body
                return@launch
            }
            val plan = ScenarioDeleteSafety.artifactPlan(
                queue.items.map {
                    it.scenario.definition
                },
                localeIsRu,
            )
            if (plan.isEmpty()) startRun(queue, confirmed = false) else runConfirm = queue to plan
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = SettingsChrome.SCREEN_HORIZONTAL_DP.dp,
                end = SettingsChrome.SCREEN_HORIZONTAL_DP.dp,
                top = 8.dp,
                bottom = VoxCompactListStyle.LIST_FAB_CLEARANCE_DP.dp,
            ),
        ) {
            item(key = "header") {
                Column(
                    modifier = Modifier.padding(bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.settings_scenarios_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (batchState.running) {
                        Text(
                            text = if (batchState.cleaningUp) {
                                stringResource(R.string.settings_scenarios_cleaning)
                            } else {
                                stringResource(
                                    R.string.settings_scenarios_progress,
                                    batchState.currentIndex,
                                    batchState.total,
                                    batchState.currentLabel.orEmpty(),
                                )
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                        OutlinedButton(
                            onClick = { batch.stop(reason = "ui_stop") },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.settings_app_explorer_stop))
                        }
                    } else {
                        Button(
                            onClick = { requestRun() },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                            Text(
                                text = stringResource(R.string.settings_scenarios_run_all),
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }
                        batchState.completionBanner?.let { banner ->
                            Text(
                                text = banner,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.semantics {
                                    liveRegion = LiveRegionMode.Polite
                                },
                            )
                        }
                        batchState.summaryFile?.takeIf { it.exists() }?.let { file ->
                            OutlinedButton(
                                onClick = {
                                    shareExplorerBatchReport(
                                        context,
                                        file,
                                        R.string.settings_scenarios_share_subject,
                                    )
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = null)
                                Text(
                                    text = stringResource(R.string.settings_scenarios_share),
                                    modifier = Modifier.padding(start = 8.dp),
                                )
                            }
                        }
                    }
                }
            }

            for (category in DefaultAppCategoryGroup.orderedCategories) {
                val catScenarios = scenarios.filter { it.categoryId == category.id }
                if (catScenarios.isEmpty()) continue
                val assigned = selections[category] != null
                item(key = "cat_${category.id}") {
                    val label = categoryLabel(category)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (assigned) {
                                label
                            } else {
                                stringResource(R.string.settings_scenarios_unassigned, label)
                            },
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .semantics { heading() },
                        )
                        if (assigned && !batchState.running) {
                            CompactActionIconButton(
                                icon = Icons.Rounded.PlayArrow,
                                contentDescription = stringResource(
                                    R.string.settings_scenarios_run_category_a11y,
                                    label,
                                ),
                                onClick = { requestRun(categoryFilter = category.id) },
                            )
                        }
                    }
                }
                items(catScenarios, key = { it.id }) { scenario ->
                    ScenarioRow(
                        scenario = scenario,
                        result = results[scenario.id],
                        localeIsRu = localeIsRu,
                        editable = !batchState.running,
                        onToggle = { enabled ->
                            scope.launch { registry.setEnabled(scenario.id, enabled) }
                        },
                        onOpen = { editId = scenario.id },
                        onDelete = { pendingDelete = scenario },
                    )
                }
            }
        }

        if (!batchState.running) {
            VoxAbovePillFab(
                onClick = { showQuickAdd = true },
                contentDescription = stringResource(R.string.settings_scenarios_fab_a11y),
                modifier = Modifier.align(Alignment.BottomEnd),
            )
        }
    }

    val editing = editId?.let { id -> scenarios.firstOrNull { it.id == id } }
    if (editing != null) {
        ScenarioEditSheet(
            scenario = editing,
            result = results[editing.id],
            localeIsRu = localeIsRu,
            categoryLabel = ::categoryLabel,
            onDismiss = { editId = null },
            onSave = { title, prompt, category ->
                scope.launch {
                    registry.updateCustom(
                        editing.id,
                        title = title,
                        prompt = prompt,
                        categoryId = category,
                    )
                }
                editId = null
            },
            onRun = {
                editId = null
                requestRun(scenarioId = editing.id)
            },
        )
    }

    if (showQuickAdd) {
        val dictation = rememberScenarioDictation()
        val pickerOrder = remember { orderedForPicker(quickCategory) }
        val titleLabel = stringResource(R.string.settings_scenarios_quick_title_hint)
        val promptLabel = stringResource(R.string.settings_scenarios_quick_prompt_hint)
        VoxQuickAddSheet(
            visible = true,
            onDismiss = {
                dictation.stop("dismiss")
                showQuickAdd = false
            },
            primaryText = quickTitle,
            onPrimaryTextChange = {
                dictation.stop("typing")
                quickTitle = it
            },
            placeholder = titleLabel,
            primaryFieldContentDescription = stringResource(
                R.string.settings_scenarios_quick_title_a11y,
            ),
            onSubmit = {
                dictation.stop("submit")
                val title = quickTitle.trim()
                val prompt = quickPrompt.trim().ifEmpty { title }
                if (title.isNotEmpty()) {
                    scope.launch {
                        registry.createCustom(
                            categoryId = quickCategory,
                            title = title,
                            prompt = prompt,
                        )
                    }
                    quickTitle = ""
                    quickPrompt = ""
                    showQuickAdd = false
                }
            },
            submitContentDescription = stringResource(
                R.string.settings_scenarios_quick_submit_a11y,
            ),
            chips = pickerOrder.map { cat ->
                val label = categoryLabel(cat)
                VoxQuickAddChip(
                    id = cat.id,
                    label = label,
                    contentDescription = label,
                    selected = quickCategory == cat.id,
                    onClick = { quickCategory = cat.id },
                )
            },
            secondaryContent = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(R.string.settings_scenarios_voice_title),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        ScenarioDictationButton(dictation, "title", titleLabel) { quickTitle = it }
                    }
                    DictatedField(
                        dictation = dictation,
                        field = "prompt",
                        label = promptLabel,
                        value = quickPrompt,
                        onValueChange = { quickPrompt = it },
                        minLines = 2,
                    )
                    ScenarioDictationStatus(dictation)
                }
            },
        )
    }

    pendingDelete?.let { deleting ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.settings_scenarios_delete_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.settings_scenarios_delete_body,
                        deleting.definition.title(localeIsRu),
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch { registry.deleteCustom(deleting.id) }
                        pendingDelete = null
                    },
                ) {
                    Text(stringResource(R.string.settings_scenarios_delete_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.settings_scenarios_delete_cancel))
                }
            },
        )
    }

    runConfirm?.let { (queue, plan) ->
        val body = stringResource(R.string.settings_scenarios_run_confirm_body, queue.items.size) +
            "\n\n" + plan.confirmationLines(localeIsRu).joinToString("\n")
        AlertDialog(
            onDismissRequest = { runConfirm = null },
            title = { Text(stringResource(R.string.settings_scenarios_run_confirm_title)) },
            text = { Text(body, modifier = Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = {
                TextButton(
                    onClick = {
                        runConfirm = null
                        startRun(queue, confirmed = true)
                    },
                ) {
                    Text(stringResource(R.string.settings_scenarios_run_confirm_start))
                }
            },
            dismissButton = {
                TextButton(onClick = { runConfirm = null }) {
                    Text(stringResource(R.string.settings_scenarios_run_confirm_cancel))
                }
            },
        )
    }

    batchState.agentConfirmation?.let { summary ->
        AlertDialog(
            onDismissRequest = { batch.answerAgentConfirmation(false) },
            title = { Text(stringResource(R.string.settings_scenarios_agent_confirm_title)) },
            text = { Text(summary) },
            confirmButton = {
                TextButton(onClick = { batch.answerAgentConfirmation(true) }) {
                    Text(stringResource(R.string.settings_scenarios_agent_confirm_yes))
                }
            },
            dismissButton = {
                TextButton(onClick = { batch.answerAgentConfirmation(false) }) {
                    Text(stringResource(R.string.settings_scenarios_run_confirm_cancel))
                }
            },
        )
    }

    notice?.let { res ->
        AlertDialog(
            onDismissRequest = { notice = null },
            text = { Text(stringResource(res)) },
            confirmButton = {
                TextButton(onClick = { notice = null }) {
                    Text(stringResource(android.R.string.ok))
                }
            },
        )
    }
}

private fun orderedForPicker(selected: String): List<DefaultAppCategory> {
    val all = DefaultAppCategoryGroup.orderedCategories
    val first = all.firstOrNull { it.id == selected } ?: return all
    return listOf(first) + all.filter { it != first }
}

@Composable
private fun DictatedField(
    dictation: ScenarioDictation,
    field: String,
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    minLines: Int = 1,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = value,
            onValueChange = {
                dictation.stop("typing")
                onValueChange(it)
            },
            modifier = Modifier.weight(1f),
            label = { Text(label) },
            minLines = minLines,
            maxLines = 5,
        )
        ScenarioDictationButton(dictation, field, label, onValueChange)
    }
}

@Composable
private fun ScenarioRow(
    scenario: Scenario,
    result: ScenarioResult?,
    localeIsRu: Boolean,
    editable: Boolean,
    onToggle: (Boolean) -> Unit,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
) {
    val title = scenario.definition.title(localeIsRu)
    val type = stringResource(
        if (scenario.type == ScenarioType.BUILTIN) {
            R.string.settings_scenarios_type_builtin
        } else {
            R.string.settings_scenarios_type_custom
        },
    )
    val subtitle = if (result != null) "$type · ${statusLabel(result.status)}" else type
    val state = stringResource(
        if (scenario.enabled) {
            R.string.settings_scenarios_state_on
        } else {
            R.string.settings_scenarios_state_off
        },
    )
    val enableCd = stringResource(R.string.settings_scenarios_enable_a11y, title)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompactListRow(
            title = title,
            subtitle = subtitle,
            onClick = { if (editable) onOpen() },
            rowContentDescription = "$title. $subtitle. $state",
            modifier = Modifier.weight(1f),
        )
        if (scenario.type == ScenarioType.CUSTOM && editable) {
            CompactDeleteIconButton(
                itemLabel = title,
                onClick = onDelete,
                contentDescriptionPrefix = stringResource(R.string.settings_scenarios_delete),
            )
        }
        Switch(
            checked = scenario.enabled,
            onCheckedChange = onToggle,
            enabled = editable,
            modifier = Modifier
                .padding(start = 4.dp)
                .semantics { contentDescription = enableCd },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScenarioEditSheet(
    scenario: Scenario,
    result: ScenarioResult?,
    localeIsRu: Boolean,
    categoryLabel: (DefaultAppCategory) -> String,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit,
    onRun: () -> Unit,
) {
    val def = scenario.definition
    val custom = scenario.type == ScenarioType.CUSTOM
    val dictation = rememberScenarioDictation()
    var title by remember(scenario.id) { mutableStateOf(def.title(localeIsRu)) }
    var prompt by remember(scenario.id) { mutableStateOf(def.promptFor(localeIsRu)) }
    var category by remember(scenario.id) { mutableStateOf(def.categoryId) }
    val dismiss = {
        dictation.stop("dismiss")
        onDismiss()
    }
    ModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (custom) {
                DictatedField(
                    dictation = dictation,
                    field = "title",
                    label = stringResource(R.string.settings_scenarios_quick_title_hint),
                    value = title,
                    onValueChange = { title = it },
                )
                DictatedField(
                    dictation = dictation,
                    field = "prompt",
                    label = stringResource(R.string.settings_scenarios_quick_prompt_hint),
                    value = prompt,
                    onValueChange = { prompt = it },
                    minLines = 3,
                )
                ScenarioDictationStatus(dictation)
                Text(
                    text = stringResource(R.string.settings_scenarios_category),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.semantics { heading() },
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    orderedForPicker(def.categoryId).forEach { cat ->
                        FilterChip(
                            selected = category == cat.id,
                            onClick = { category = cat.id },
                            label = { Text(categoryLabel(cat)) },
                        )
                    }
                }
            } else {
                Text(
                    text = def.title(localeIsRu),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { heading() },
                )
                Text(text = def.promptFor(localeIsRu), style = MaterialTheme.typography.bodyMedium)
                if (def.steps.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.settings_scenarios_steps),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.semantics { heading() },
                    )
                    def.steps.forEachIndexed { index, step ->
                        val name = if (localeIsRu) step.titleRu else step.titleEn
                        val outcome = result?.steps?.firstOrNull { it.stepId == step.id }
                        Text(
                            text = buildString {
                                append(index + 1).append(". ").append(name)
                                if (outcome !=
                                    null
                                ) {
                                    append(" — ").append(statusLabel(outcome.status))
                                }
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                def.cleanupScenarioId?.let(BuiltinScenarioPacks::byId)?.let { cleanup ->
                    Text(
                        text = stringResource(
                            R.string.settings_scenarios_cleanup,
                            cleanup.title(localeIsRu),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (result != null) {
                ScenarioResultDetails(result, localeIsRu)
            }

            if (custom) {
                Button(
                    onClick = {
                        dictation.stop("save")
                        onSave(title.trim(), prompt.trim(), category)
                    },
                    enabled = title.isNotBlank() && prompt.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.settings_scenarios_save))
                }
            }
            OutlinedButton(
                onClick = {
                    dictation.stop("run")
                    onRun()
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.settings_scenarios_run_one))
            }
        }
    }
}

@Composable
private fun ScenarioResultDetails(result: ScenarioResult, localeIsRu: Boolean) {
    val seconds = (result.durationMs / 1000L).toInt()
    val lines = buildList {
        add(stringResource(R.string.settings_scenarios_result, statusLabel(result.status), seconds))
        result.verifierDetail?.let { add(stringResource(R.string.settings_scenarios_verifier, it)) }
        result.error?.takeIf { it != result.verifierDetail }?.let {
            add(stringResource(R.string.settings_scenarios_reason, it))
            ScenarioBatchCopy.reasonHint(it, localeIsRu)?.let { hint -> add(hint) }
        }
        when (result.cleanupStatus) {
            ScenarioCleanupStatus.PASSED -> add(
                stringResource(R.string.settings_scenarios_cleanup_ok),
            )
            ScenarioCleanupStatus.FAILED, ScenarioCleanupStatus.SKIPPED -> add(
                stringResource(
                    R.string.settings_scenarios_cleanup_failed,
                    ScenarioBatchCopy.leftoverName(result.leftover.orEmpty(), localeIsRu),
                ),
            )
            else -> Unit
        }
    }
    Text(
        text = lines.joinToString("\n"),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun statusLabel(status: ScenarioRunStatus): String = stringResource(
    when (status) {
        ScenarioRunStatus.PASSED -> R.string.settings_scenarios_status_passed
        ScenarioRunStatus.FAILED -> R.string.settings_scenarios_status_failed
        ScenarioRunStatus.SKIPPED -> R.string.settings_scenarios_status_skipped
        ScenarioRunStatus.UNSUPPORTED -> R.string.settings_scenarios_status_unsupported
    },
)
