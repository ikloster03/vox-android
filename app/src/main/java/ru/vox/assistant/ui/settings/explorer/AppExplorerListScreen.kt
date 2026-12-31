package ru.vox.assistant.ui.settings.explorer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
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
import kotlinx.coroutines.launch
import ru.vox.assistant.R
import ru.vox.assistant.VoxApp
import ru.vox.assistant.data.actionmemory.AppPackageVersions
import ru.vox.assistant.data.explorer.AppUiMap
import ru.vox.assistant.data.explorer.ExplorerBatchAppStatus
import ru.vox.assistant.data.explorer.ExplorerBatchQueueBuilder
import ru.vox.assistant.data.explorer.ExplorerBatchStatus
import ru.vox.assistant.data.explorer.ExplorerBatchSummary
import ru.vox.assistant.data.explorer.ExplorerStepBudgetStore
import ru.vox.assistant.ui.common.storageReady
import ru.vox.assistant.ui.components.CompactActionIconButton
import ru.vox.assistant.ui.components.CompactDeleteIconButton
import ru.vox.assistant.ui.components.CompactListRow
import ru.vox.assistant.ui.components.VoxAbovePillFab
import ru.vox.assistant.ui.components.VoxCompactListStyle
import ru.vox.assistant.ui.settings.SettingsChrome
import ru.vox.assistant.ui.settings.SettingsGroupCard
import ru.vox.feature.a11y.VoxAccessibilityService
import ru.vox.feature.a11y.explorer.ExplorerConfig

@Composable
fun AppExplorerListScreen(
    onOpenDetail: (String) -> Unit,
    onOpenPicker: () -> Unit,
    modifier: Modifier = Modifier,
    completionBanner: String? = null,
    onCompletionBannerShown: () -> Unit = {},
) {
    val context = LocalContext.current
    val app = remember { context.applicationContext as VoxApp }
    val store = remember { app.appUiMapStore }
    if (!storageReady(store.loadState, store::load)) return
    val scope = rememberCoroutineScope()
    val session = remember { app.appExplorerSession }
    val batchSession = remember { app.appExplorerBatchSession }
    val maps by store.maps.collectAsState()
    val sessionState by session.state.collectAsState()
    val batchState by batchSession.state.collectAsState()
    var pendingDelete by remember { mutableStateOf<AppUiMap?>(null) }
    var a11yNeeded by remember { mutableStateOf(false) }
    var batchConfirm by remember { mutableStateOf<ExplorerBatchQueueBuilder.Result?>(null) }
    var batchEmptyDialog by remember { mutableStateOf(false) }
    val stepBudgetStore = remember { ExplorerStepBudgetStore(context) }
    var stepBudget by remember { mutableStateOf(stepBudgetStore.getMaxSteps()) }
    val localeIsRu = context.resources.configuration.locales[0]
        .language.startsWith("ru", ignoreCase = true)
    val bannerText = completionBanner
        ?: batchState.completionBanner?.takeIf { !batchState.running }
        ?: sessionState.completionBanner?.takeIf { !sessionState.running && !batchState.running }
    val scenarioSession = remember { app.scenarioBatchSession }
    val scenarioState by scenarioSession.state.collectAsState()
    val anyRunning = sessionState.running || batchState.running || scenarioState.running
    var subsection by rememberSaveable {
        mutableStateOf(
            if (scenarioState.running || scenarioState.focusRequested) {
                ExplorerSubsection.SCENARIOS
            } else {
                ExplorerSubsection.EXPLORATION
            },
        )
    }
    LaunchedEffect(scenarioState.focusRequested) {
        if (scenarioState.focusRequested) {
            subsection = ExplorerSubsection.SCENARIOS
            scenarioSession.consumeFocusRequest()
        }
    }

    LaunchedEffect(bannerText) {
        if (!bannerText.isNullOrBlank()) {
            onCompletionBannerShown()
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        ExplorerSubsectionTabs(
            selected = subsection,
            onSelect = { subsection = it },
            modifier = Modifier
                .padding(horizontal = SettingsChrome.SCREEN_HORIZONTAL_DP.dp)
                .padding(top = 8.dp, bottom = 4.dp),
        )
        if (subsection == ExplorerSubsection.SCENARIOS) {
            ScenariosTabContent(modifier = Modifier.fillMaxSize())
        } else {
            Box(modifier = Modifier.fillMaxSize()) {
                if (maps.isEmpty() && !anyRunning) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(SettingsChrome.ScreenContentPadding)
                            .padding(bottom = VoxCompactListStyle.LIST_FAB_CLEARANCE_DP.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.settings_app_explorer_screen_hint),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.semantics { heading() },
                        )
                        StepBudgetSelector(
                            selected = stepBudget,
                            enabled = !anyRunning,
                            onSelect = { value ->
                                stepBudget = value
                                stepBudgetStore.setMaxSteps(value)
                            },
                            modifier = Modifier.padding(top = 16.dp),
                        )
                        BatchExploreButton(
                            enabled = !anyRunning,
                            onClick = {
                                if (VoxAccessibilityService.instance == null) {
                                    a11yNeeded = true
                                } else {
                                    val preview = batchSession.previewQueue()
                                    if (preview.items.isEmpty()) {
                                        batchEmptyDialog = true
                                    } else {
                                        batchConfirm = preview
                                    }
                                }
                            },
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        if (!bannerText.isNullOrBlank()) {
                            CompletionBanner(
                                text = bannerText,
                                modifier = Modifier.padding(top = 16.dp),
                            )
                        }
                        batchState.summary?.takeIf { !anyRunning }?.let { summary ->
                            BatchSummaryCard(
                                summary = summary,
                                onShare = batchState.summaryFile?.let { file ->
                                    { shareExplorerBatchReport(context, file) }
                                },
                                modifier = Modifier.padding(top = 12.dp),
                            )
                        }
                        Text(
                            text = stringResource(R.string.settings_app_explorer_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 24.dp),
                        )
                    }
                } else {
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
                                text = stringResource(R.string.settings_app_explorer_screen_hint),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .padding(bottom = 12.dp)
                                    .semantics { heading() },
                            )
                        }
                        item {
                            StepBudgetSelector(
                                selected = stepBudget,
                                enabled = !anyRunning,
                                onSelect = { value ->
                                    stepBudget = value
                                    stepBudgetStore.setMaxSteps(value)
                                },
                                modifier = Modifier.padding(bottom = 8.dp),
                            )
                        }
                        item {
                            BatchExploreButton(
                                enabled = !anyRunning,
                                onClick = {
                                    if (VoxAccessibilityService.instance == null) {
                                        a11yNeeded = true
                                    } else {
                                        val preview = batchSession.previewQueue()
                                        if (preview.items.isEmpty()) {
                                            batchEmptyDialog = true
                                        } else {
                                            batchConfirm = preview
                                        }
                                    }
                                },
                                modifier = Modifier.padding(bottom = 12.dp),
                            )
                        }
                        if (!bannerText.isNullOrBlank() && !anyRunning) {
                            item {
                                CompletionBanner(
                                    text = bannerText,
                                    modifier = Modifier.padding(bottom = 12.dp),
                                )
                            }
                        }
                        batchState.summary?.takeIf { !anyRunning }?.let { summary ->
                            item {
                                BatchSummaryCard(
                                    summary = summary,
                                    onShare = batchState.summaryFile?.let { file ->
                                        { shareExplorerBatchReport(context, file) }
                                    },
                                    modifier = Modifier.padding(bottom = 12.dp),
                                )
                            }
                        }
                        if (batchState.running) {
                            item {
                                AppExplorerProgressCard(
                                    label = batchState.currentLabel.orEmpty(),
                                    title = stringResource(
                                        R.string.settings_app_explorer_batch_progress_title,
                                        batchState.currentIndex.coerceAtLeast(1),
                                        batchState.total,
                                        batchState.currentLabel
                                            ?: batchState.queue.firstOrNull()?.appLabel.orEmpty(),
                                    ),
                                    screens = batchState.progress?.screensFound ?: 0,
                                    steps = batchState.progress?.stepsTaken ?: 0,
                                    onStop = { batchSession.stop() },
                                    modifier = Modifier.padding(bottom = 12.dp),
                                )
                            }
                        } else if (sessionState.running) {
                            item {
                                AppExplorerProgressCard(
                                    label =
                                    sessionState.appLabel ?: sessionState.packageName.orEmpty(),
                                    screens = sessionState.progress?.screensFound ?: 0,
                                    steps = sessionState.progress?.stepsTaken ?: 0,
                                    onStop = { session.stop() },
                                    modifier = Modifier.padding(bottom = 12.dp),
                                )
                            }
                        }
                        item {
                            SettingsGroupCard {
                                maps.forEachIndexed { index, map ->
                                    val currentCode = AppPackageVersions.installedVersionCodeOrNull(
                                        context,
                                        map.packageName,
                                    )
                                    val currentName = if (currentCode != null) {
                                        AppPackageVersions.versionName(context, map.packageName)
                                    } else {
                                        ""
                                    }
                                    val outdated = map.isOutdated(currentCode)
                                    val title = buildString {
                                        append(map.appLabel.ifBlank { map.packageName })
                                        if (outdated) {
                                            append(" · ")
                                            append(
                                                context.getString(
                                                    R.string.settings_app_explorer_outdated_badge,
                                                ),
                                            )
                                        }
                                    }
                                    val subtitle = when {
                                        currentCode == null ->
                                            context.getString(
                                                R.string.settings_app_explorer_row_uninstalled,
                                            )
                                        outdated -> context.getString(
                                            R.string.settings_app_explorer_row_outdated,
                                            currentName.ifBlank { currentCode.toString() },
                                        )
                                        else -> context.getString(
                                            R.string.settings_app_explorer_row_version,
                                            map.appVersionName.ifBlank {
                                                map.appVersionCode.toString()
                                            },
                                            map.screens.size,
                                        )
                                    }
                                    CompactListRow(
                                        title = title,
                                        subtitle = subtitle,
                                        onClick = { onOpenDetail(map.packageName) },
                                        rowContentDescription = stringResource(
                                            R.string.settings_app_explorer_row_a11y,
                                            title,
                                            subtitle,
                                        ),
                                        trailing = {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                CompactActionIconButton(
                                                    icon = Icons.Rounded.Refresh,
                                                    contentDescription = stringResource(
                                                        R.string.settings_app_explorer_refresh_a11y,
                                                        map.appLabel,
                                                    ),
                                                    onClick = {
                                                        if (anyRunning) {
                                                            return@CompactActionIconButton
                                                        }
                                                        if (VoxAccessibilityService.instance ==
                                                            null
                                                        ) {
                                                            a11yNeeded = true
                                                        } else {
                                                            session.start(
                                                                map.packageName,
                                                                map.appLabel,
                                                            )
                                                        }
                                                    },
                                                )
                                                CompactDeleteIconButton(
                                                    itemLabel = map.appLabel,
                                                    onClick = { pendingDelete = map },
                                                )
                                            }
                                        },
                                    )
                                    if (index < maps.lastIndex) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(
                                                start = SettingsChrome.DIVIDER_INSET_DP.dp,
                                            ),
                                            color = MaterialTheme.colorScheme.outlineVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                VoxAbovePillFab(
                    onClick = {
                        if (anyRunning) return@VoxAbovePillFab
                        if (VoxAccessibilityService.instance == null) {
                            a11yNeeded = true
                        } else {
                            onOpenPicker()
                        }
                    },
                    contentDescription = stringResource(R.string.settings_app_explorer_fab_a11y),
                    modifier = Modifier.align(Alignment.BottomEnd),
                )
            }
        } // else exploration

        pendingDelete?.let { map ->
            AlertDialog(
                onDismissRequest = { pendingDelete = null },
                title = { Text(stringResource(R.string.settings_app_explorer_delete_title)) },
                text = {
                    Text(
                        stringResource(
                            R.string.settings_app_explorer_delete_body,
                            map.appLabel.ifBlank { map.packageName },
                        ),
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            scope.launch { store.delete(map.packageName) }
                            pendingDelete = null
                        },
                    ) {
                        Text(stringResource(R.string.settings_app_explorer_delete_confirm))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingDelete = null }) {
                        Text(stringResource(R.string.settings_app_explorer_delete_cancel))
                    }
                },
            )
        }

        if (a11yNeeded) {
            AlertDialog(
                onDismissRequest = { a11yNeeded = false },
                title = { Text(stringResource(R.string.settings_app_explorer)) },
                text = { Text(stringResource(R.string.settings_app_explorer_a11y_needed)) },
                confirmButton = {
                    TextButton(onClick = { a11yNeeded = false }) {
                        Text(stringResource(R.string.settings_app_explorer_delete_cancel))
                    }
                },
            )
        }

        if (batchEmptyDialog) {
            AlertDialog(
                onDismissRequest = { batchEmptyDialog = false },
                title = {
                    Text(stringResource(R.string.settings_app_explorer_batch_confirm_title))
                },
                text = { Text(stringResource(R.string.settings_app_explorer_batch_empty)) },
                confirmButton = {
                    TextButton(onClick = { batchEmptyDialog = false }) {
                        Text(stringResource(R.string.settings_app_explorer_batch_confirm_cancel))
                    }
                },
            )
        }

        batchConfirm?.let { preview ->
            val listText = preview.items.joinToString("\n") { "• ${it.appLabel}" }
            val eta = ExplorerBatchQueueBuilder.formatEta(preview.estimatedDurationMs, localeIsRu)
            AlertDialog(
                onDismissRequest = { batchConfirm = null },
                title = {
                    Text(stringResource(R.string.settings_app_explorer_batch_confirm_title))
                },
                text = {
                    Text(
                        stringResource(
                            R.string.settings_app_explorer_batch_confirm_body,
                            preview.count,
                            eta,
                            listText,
                        ),
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            batchConfirm = null
                            if (VoxAccessibilityService.instance == null) {
                                a11yNeeded = true
                            } else if (!session.state.value.running) {
                                batchSession.start(preview)
                            }
                        },
                    ) {
                        Text(stringResource(R.string.settings_app_explorer_batch_confirm_start))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { batchConfirm = null }) {
                        Text(stringResource(R.string.settings_app_explorer_batch_confirm_cancel))
                    }
                },
            )
        }
    } // Column
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StepBudgetSelector(
    selected: Int,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val a11y = stringResource(R.string.settings_app_explorer_step_budget_a11y)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = a11y },
    ) {
        Text(
            text = stringResource(R.string.settings_app_explorer_step_budget),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 8.dp),
        ) {
            ExplorerConfig.STEP_BUDGET_CHOICES.forEach { value ->
                FilterChip(
                    selected = selected == value,
                    onClick = { if (enabled) onSelect(value) },
                    enabled = enabled,
                    label = { Text(value.toString()) },
                )
            }
        }
        Text(
            text = stringResource(R.string.settings_app_explorer_step_budget_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun BatchExploreButton(
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val a11y = stringResource(R.string.settings_app_explorer_batch_action_a11y)
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = a11y },
    ) {
        Text(stringResource(R.string.settings_app_explorer_batch_action))
    }
}

@Composable
private fun BatchSummaryCard(
    summary: ExplorerBatchSummary,
    onShare: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val title = stringResource(R.string.settings_app_explorer_batch_share)
    val subtitle = stringResource(
        R.string.settings_app_explorer_batch_summary_subtitle,
        batchStatusLabel(summary.batchStatus),
        summary.exploredCount,
        summary.totalApps,
    )
    SettingsGroupCard(modifier = modifier) {
        if (onShare != null) {
            CompactListRow(
                title = title,
                subtitle = subtitle,
                onClick = onShare,
                rowContentDescription = "$title. $subtitle",
                trailing = {
                    CompactActionIconButton(
                        icon = Icons.Rounded.Share,
                        contentDescription = stringResource(
                            R.string.settings_app_explorer_batch_share_a11y,
                        ),
                        onClick = onShare,
                    )
                },
            )
        }
        summary.results.forEach { result ->
            HorizontalDivider(
                modifier = Modifier.padding(start = SettingsChrome.DIVIDER_INSET_DP.dp),
                color = MaterialTheme.colorScheme.outlineVariant,
            )
            val rowTitle = "${result.appLabel.ifBlank { result.packageName }} · " +
                appStatusLabel(result.status)
            val rowSubtitle = stringResource(
                R.string.settings_app_explorer_batch_result_row,
                result.stepsTaken,
                result.durationMs / 1000L,
                result.screensFound,
                result.recipesFound,
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics(mergeDescendants = true) {}
                    .padding(
                        horizontal = VoxCompactListStyle.ROW_HORIZONTAL_DP.dp,
                        vertical = VoxCompactListStyle.ROW_VERTICAL_DP.dp,
                    ),
            ) {
                Text(
                    text = rowTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = rowSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun batchStatusLabel(status: ExplorerBatchStatus): String = stringResource(
    when (status) {
        ExplorerBatchStatus.CANCELLED -> R.string.settings_app_explorer_batch_status_cancelled
        ExplorerBatchStatus.INTERRUPTED -> R.string.settings_app_explorer_batch_status_interrupted
        ExplorerBatchStatus.COMPLETED_WITH_ERRORS ->
            R.string.settings_app_explorer_batch_status_completed_errors
        else -> R.string.settings_app_explorer_batch_status_completed
    },
)

@Suppress("DEPRECATION")
@Composable
private fun appStatusLabel(status: ExplorerBatchAppStatus): String = stringResource(
    when (status) {
        ExplorerBatchAppStatus.COMPLETED -> R.string.settings_app_explorer_batch_status_completed
        ExplorerBatchAppStatus.BUDGET_REACHED -> R.string.settings_app_explorer_batch_status_budget
        ExplorerBatchAppStatus.LOST_APP -> R.string.settings_app_explorer_batch_status_lost_app
        ExplorerBatchAppStatus.NOTHING_TO_EXPLORE ->
            R.string.settings_app_explorer_batch_status_nothing
        ExplorerBatchAppStatus.PARTIAL ->
            R.string.settings_app_explorer_batch_status_partial
        ExplorerBatchAppStatus.FAILED -> R.string.settings_app_explorer_batch_status_failed
        ExplorerBatchAppStatus.CANCELLED ->
            R.string.settings_app_explorer_batch_status_cancelled
        ExplorerBatchAppStatus.INTERRUPTED ->
            R.string.settings_app_explorer_batch_status_interrupted
    },
)

@Composable
private fun CompletionBanner(text: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
        ),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(16.dp),
        )
    }
}
