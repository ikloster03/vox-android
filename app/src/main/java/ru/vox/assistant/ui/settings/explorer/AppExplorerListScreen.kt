package ru.vox.assistant.ui.settings.explorer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ru.vox.assistant.R
import ru.vox.assistant.VoxApp
import ru.vox.assistant.data.actionmemory.AppPackageVersions
import ru.vox.assistant.data.explorer.AppUiMap
import ru.vox.assistant.ui.components.CompactActionIconButton
import ru.vox.assistant.ui.components.CompactDeleteIconButton
import ru.vox.assistant.ui.components.CompactListRow
import ru.vox.assistant.ui.components.VoxAbovePillFab
import ru.vox.assistant.ui.components.VoxCompactListStyle
import ru.vox.assistant.ui.settings.SettingsChrome
import ru.vox.assistant.ui.settings.SettingsGroupCard
import ru.vox.feature.a11y.VoxAccessibilityService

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
    val session = remember { app.appExplorerSession }
    val maps by store.maps.collectAsState()
    val sessionState by session.state.collectAsState()
    var pendingDelete by remember { mutableStateOf<AppUiMap?>(null) }
    var a11yNeeded by remember { mutableStateOf(false) }
    val bannerText = completionBanner
        ?: sessionState.completionBanner?.takeIf { !sessionState.running }

    LaunchedEffect(bannerText) {
        if (!bannerText.isNullOrBlank()) {
            onCompletionBannerShown()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (maps.isEmpty() && !sessionState.running) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(SettingsChrome.ScreenContentPadding),
            ) {
                Text(
                    text = stringResource(R.string.settings_app_explorer_screen_hint),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { heading() },
                )
                if (!bannerText.isNullOrBlank()) {
                    CompletionBanner(
                        text = bannerText,
                        modifier = Modifier.padding(top = 16.dp),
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
                if (!bannerText.isNullOrBlank() && !sessionState.running) {
                    item {
                        CompletionBanner(
                            text = bannerText,
                            modifier = Modifier.padding(bottom = 12.dp),
                        )
                    }
                }
                if (sessionState.running) {
                    item {
                        AppExplorerProgressCard(
                            label = sessionState.appLabel ?: sessionState.packageName.orEmpty(),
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
                                    append(context.getString(R.string.settings_app_explorer_outdated_badge))
                                }
                            }
                            val subtitle = when {
                                currentCode == null ->
                                    context.getString(R.string.settings_app_explorer_row_uninstalled)
                                outdated -> context.getString(
                                    R.string.settings_app_explorer_row_outdated,
                                    currentName.ifBlank { currentCode.toString() },
                                )
                                else -> context.getString(
                                    R.string.settings_app_explorer_row_version,
                                    map.appVersionName.ifBlank { map.appVersionCode.toString() },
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
                                                if (VoxAccessibilityService.instance == null) {
                                                    a11yNeeded = true
                                                } else {
                                                    session.start(map.packageName, map.appLabel)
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
                        store.delete(map.packageName)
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
}

@Composable
private fun CompletionBanner(
    text: String,
    modifier: Modifier = Modifier,
) {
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
