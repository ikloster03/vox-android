package ru.vox.assistant.ui.settings.explorer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.vox.assistant.R
import ru.vox.assistant.VoxApp
import ru.vox.assistant.data.defaultapps.DefaultAppCategory
import ru.vox.assistant.data.defaultapps.DefaultAppCategoryGroup
import ru.vox.assistant.data.scenarios.Scenario
import ru.vox.assistant.data.scenarios.ScenarioDeleteSafety
import ru.vox.assistant.data.scenarios.ScenarioQueueBuilder
import ru.vox.assistant.device.InstalledAppsCatalog
import ru.vox.assistant.ui.components.CompactActionIconButton
import ru.vox.assistant.ui.components.CompactDeleteIconButton
import ru.vox.assistant.ui.components.CompactListRow
import ru.vox.assistant.ui.components.VoxAbovePillFab
import ru.vox.assistant.ui.components.VoxCompactListStyle
import ru.vox.assistant.ui.components.VoxQuickAddChip
import ru.vox.assistant.ui.components.VoxQuickAddSheet
import ru.vox.assistant.ui.settings.SettingsChrome
import ru.vox.core.data.scenarios.ScenarioType
import ru.vox.feature.a11y.VoxAccessibilityService

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScenariosTabContent(
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val app = remember { context.applicationContext as VoxApp }
    val registry = remember { app.scenarioRegistry }
    val batch = remember { app.scenarioBatchSession }
    val scenarios by registry.scenarios.collectAsState()
    val batchState by batch.state.collectAsState()
    val localeIsRu = context.resources.configuration.locales[0]
        .language.startsWith("ru", ignoreCase = true)

    var editTarget by remember { mutableStateOf<Scenario?>(null) }
    var pendingDelete by remember { mutableStateOf<Scenario?>(null) }
    var showQuickAdd by remember { mutableStateOf(false) }
    var quickTitle by remember { mutableStateOf("") }
    var quickPrompt by remember { mutableStateOf("") }
    var quickCategory by remember {
        mutableStateOf(DefaultAppCategory.CLOCKS.id)
    }
    var a11yNeeded by remember { mutableStateOf(false) }
    var runConfirm by remember { mutableStateOf<Pair<ScenarioQueueBuilder.Result, ScenarioDeleteSafety.ArtifactPlan>?>(null) }
    var runEmpty by remember { mutableStateOf(false) }

    fun previewAndMaybeStart(
        categoryFilter: String? = null,
        scenarioId: String? = null,
    ) {
        if (VoxAccessibilityService.instance == null) {
            a11yNeeded = true
            return
        }
        val catalog = InstalledAppsCatalog.fromContext(context)
        val launchable = catalog.installedPackageNames()
        val queue = ScenarioQueueBuilder.build(
            scenarios = registry.listAll(),
            selections = app.defaultAppsStore.resolvedMap(launchable, clearStale = false),
            isInstalled = { it in launchable },
            isLaunchable = { it in launchable },
            categoryFilter = categoryFilter,
            scenarioIdFilter = scenarioId,
            enabledOnly = scenarioId == null,
        )
        if (queue.items.isEmpty()) {
            runEmpty = true
            return
        }
        val plan = ScenarioDeleteSafety.artifactPlan(queue.items.map { it.scenario.definition })
        if (ScenarioDeleteSafety.requiresConfirmation(queue.items.map { it.scenario.definition })) {
            runConfirm = queue to plan
        } else {
            batch.start(confirmedQueue = queue, userConfirmedDeletes = true)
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
            item {
                Text(
                    text = stringResource(R.string.settings_scenarios_hint),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(bottom = 12.dp)
                        .semantics { heading() },
                )
            }
            item {
                TextButton(
                    onClick = { previewAndMaybeStart() },
                    enabled = !batchState.running,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .semantics {
                            contentDescription =
                                context.getString(R.string.settings_scenarios_run_all_a11y)
                        },
                ) {
                    Text(stringResource(R.string.settings_scenarios_run_all))
                }
            }
            if (batchState.running) {
                item {
                    Text(
                        text = stringResource(
                            R.string.settings_scenarios_progress,
                            batchState.currentIndex,
                            batchState.total,
                            batchState.currentLabel.orEmpty(),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                    TextButton(onClick = { batch.stop(reason = "ui_stop") }) {
                        Text(stringResource(R.string.settings_app_explorer_stop))
                    }
                }
            }
            batchState.completionBanner?.takeIf { !batchState.running }?.let { banner ->
                item {
                    Text(
                        text = banner,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
            }

            for (group in DefaultAppCategoryGroup.entries) {
                val groupScenarios = scenarios.filter { s ->
                    group.categories.any { it.id == s.categoryId }
                }
                if (groupScenarios.isEmpty()) continue
                item {
                    Text(
                        text = stringResource(group.labelRes),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier
                            .padding(top = 12.dp, bottom = 4.dp)
                            .semantics { heading() },
                    )
                }
                for (category in group.categories) {
                    val catScenarios = groupScenarios.filter { it.categoryId == category.id }
                    if (catScenarios.isEmpty()) continue
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(category.labelRes),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .weight(1f)
                                    .semantics { heading() },
                            )
                            CompactActionIconButton(
                                icon = Icons.Rounded.PlayArrow,
                                contentDescription = stringResource(
                                    R.string.settings_scenarios_run_category_a11y,
                                    stringResource(category.labelRes),
                                ),
                                onClick = { previewAndMaybeStart(categoryFilter = category.id) },
                            )
                        }
                    }
                    items(catScenarios, key = { it.id }) { scenario ->
                        ScenarioRow(
                            scenario = scenario,
                            localeIsRu = localeIsRu,
                            enabledToggle = !batchState.running,
                            onToggle = { enabled ->
                                registry.setEnabled(scenario.id, enabled)
                            },
                            onOpen = { editTarget = scenario },
                            onDelete = {
                                if (scenario.type == ScenarioType.CUSTOM) {
                                    pendingDelete = scenario
                                }
                            },
                            onRun = { previewAndMaybeStart(scenarioId = scenario.id) },
                        )
                    }
                }
            }
        }

        VoxAbovePillFab(
            onClick = { showQuickAdd = true },
            contentDescription = stringResource(R.string.settings_scenarios_fab_a11y),
            modifier = Modifier.align(Alignment.BottomEnd),
        )
    }

    val editing = editTarget
    if (editing != null) {
        ModalBottomSheet(
            onDismissRequest = { editTarget = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Column(modifier = Modifier.padding(24.dp)) {
                Text(
                    text = editing.definition.title(localeIsRu),
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(
                    text = editing.definition.promptFor(localeIsRu),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 12.dp),
                )
                if (editing.type == ScenarioType.CUSTOM) {
                    TextButton(
                        onClick = {
                            pendingDelete = editing
                            editTarget = null
                        },
                        modifier = Modifier.padding(top = 16.dp),
                    ) {
                        Text(stringResource(R.string.settings_scenarios_delete))
                    }
                }
            }
        }
    }

    VoxQuickAddSheet(
        visible = showQuickAdd,
        onDismiss = { showQuickAdd = false },
        primaryText = quickTitle,
        onPrimaryTextChange = { quickTitle = it },
        placeholder = stringResource(R.string.settings_scenarios_quick_title_hint),
        primaryFieldContentDescription = stringResource(R.string.settings_scenarios_quick_title_a11y),
        onSubmit = {
            val title = quickTitle.trim()
            val prompt = quickPrompt.trim().ifEmpty { title }
            if (title.isNotEmpty() && prompt.isNotEmpty()) {
                registry.createCustom(
                    categoryId = quickCategory,
                    title = title,
                    prompt = prompt,
                )
                quickTitle = ""
                quickPrompt = ""
                showQuickAdd = false
            }
        },
        submitContentDescription = stringResource(R.string.settings_scenarios_quick_submit_a11y),
        chips = DefaultAppCategoryGroup.orderedCategories.take(6).map { cat ->
            VoxQuickAddChip(
                id = cat.id,
                label = stringResource(cat.labelRes),
                contentDescription = stringResource(cat.labelRes),
                selected = quickCategory == cat.id,
                onClick = { quickCategory = cat.id },
            )
        },
        secondaryContent = {
            androidx.compose.material3.OutlinedTextField(
                value = quickPrompt,
                onValueChange = { quickPrompt = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                label = { Text(stringResource(R.string.settings_scenarios_quick_prompt_hint)) },
                minLines = 2,
            )
        },
    )

    val deleting = pendingDelete
    if (deleting != null) {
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
                        registry.deleteCustom(deleting.id)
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

    val confirmRun = runConfirm
    if (confirmRun != null) {
        val (queue, plan) = confirmRun
        val lines = if (localeIsRu) plan.confirmationLinesRu() else plan.confirmationLinesEn()
        AlertDialog(
            onDismissRequest = { runConfirm = null },
            title = { Text(stringResource(R.string.settings_scenarios_run_confirm_title)) },
            text = {
                Text(
                    buildString {
                        append(
                            stringResource(
                                R.string.settings_scenarios_run_confirm_body,
                                queue.items.size,
                            ),
                        )
                        append("\n\n")
                        append(lines.joinToString("\n"))
                    },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        runConfirm = null
                        batch.start(confirmedQueue = queue, userConfirmedDeletes = true)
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

    if (runEmpty) {
        AlertDialog(
            onDismissRequest = { runEmpty = false },
            title = { Text(stringResource(R.string.settings_scenarios_empty_title)) },
            text = { Text(stringResource(R.string.settings_scenarios_empty_body)) },
            confirmButton = {
                TextButton(onClick = { runEmpty = false }) {
                    Text(stringResource(android.R.string.ok))
                }
            },
        )
    }

    if (a11yNeeded) {
        AlertDialog(
            onDismissRequest = { a11yNeeded = false },
            title = { Text(stringResource(R.string.settings_app_explorer_a11y_needed)) },
            confirmButton = {
                TextButton(onClick = { a11yNeeded = false }) {
                    Text(stringResource(android.R.string.ok))
                }
            },
        )
    }
}

@Composable
private fun ScenarioRow(
    scenario: Scenario,
    localeIsRu: Boolean,
    enabledToggle: Boolean,
    onToggle: (Boolean) -> Unit,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    onRun: () -> Unit,
) {
    val title = scenario.definition.title(localeIsRu)
    val subtitle = if (scenario.type == ScenarioType.BUILTIN) {
        stringResource(R.string.settings_scenarios_type_builtin)
    } else {
        stringResource(R.string.settings_scenarios_type_custom)
    }
    val enableCd = stringResource(R.string.settings_scenarios_enable_a11y, title)
    CompactListRow(
        title = title,
        subtitle = subtitle,
        onClick = onOpen,
        rowContentDescription = "$title. $subtitle",
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CompactActionIconButton(
                    icon = Icons.Rounded.PlayArrow,
                    contentDescription = stringResource(
                        R.string.settings_scenarios_run_one_a11y,
                        title,
                    ),
                    onClick = onRun,
                )
                if (scenario.type == ScenarioType.CUSTOM) {
                    CompactDeleteIconButton(
                        itemLabel = title,
                        onClick = onDelete,
                        contentDescriptionPrefix = stringResource(R.string.settings_scenarios_delete),
                    )
                }
                Switch(
                    checked = scenario.enabled,
                    onCheckedChange = onToggle,
                    enabled = enabledToggle,
                    modifier = Modifier.semantics {
                        contentDescription = enableCd
                    },
                )
            }
        },
    )
}
