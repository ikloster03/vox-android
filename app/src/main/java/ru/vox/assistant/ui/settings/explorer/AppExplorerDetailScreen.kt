package ru.vox.assistant.ui.settings.explorer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ru.vox.assistant.R
import ru.vox.assistant.VoxApp
import ru.vox.assistant.data.actionmemory.AppPackageVersions
import ru.vox.assistant.ui.common.storageReady
import ru.vox.assistant.ui.settings.SettingsChrome
import ru.vox.assistant.ui.settings.SettingsGroupCard
import ru.vox.feature.a11y.VoxAccessibilityService

@Composable
fun AppExplorerDetailScreen(
    packageName: String,
    onDeleted: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val app = remember { context.applicationContext as VoxApp }
    val store = remember { app.appUiMapStore }
    if (!storageReady(store.loadState, store::load)) return
    val scope = rememberCoroutineScope()
    val session = remember { app.appExplorerSession }
    val maps by store.maps.collectAsState()
    val map = maps.firstOrNull { it.packageName.equals(packageName, ignoreCase = true) }
    var pendingDelete by remember { mutableStateOf(false) }
    var a11yNeeded by remember { mutableStateOf(false) }

    if (map == null) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(SettingsChrome.ScreenContentPadding),
        ) {
            Text(
                text = stringResource(R.string.settings_app_explorer_row_uninstalled),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }

    val currentCode = AppPackageVersions.installedVersionCodeOrNull(context, map.packageName)
    val currentName = if (currentCode != null) {
        AppPackageVersions.versionName(context, map.packageName)
    } else {
        ""
    }
    val outdated = map.isOutdated(currentCode)

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(SettingsChrome.ScreenContentPadding),
        verticalArrangement = Arrangement.spacedBy(SettingsChrome.GROUP_SPACING_DP.dp),
    ) {
        Text(
            text = map.appLabel.ifBlank { map.packageName },
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = map.packageName,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        SettingsGroupCard {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = stringResource(
                        R.string.settings_app_explorer_detail_version,
                        map.appVersionName.ifBlank { "—" },
                        map.appVersionCode,
                    ),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (currentCode != null) {
                    Text(
                        text = stringResource(
                            R.string.settings_app_explorer_detail_current,
                            currentName.ifBlank { "—" },
                            currentCode,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        text = stringResource(R.string.settings_app_explorer_row_uninstalled),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (outdated) {
                    Text(
                        text = stringResource(R.string.settings_app_explorer_detail_outdated),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = {
                    if (VoxAccessibilityService.instance == null) {
                        a11yNeeded = true
                    } else {
                        session.start(map.packageName, map.appLabel)
                    }
                },
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.settings_app_explorer_detail_rerun))
            }
            OutlinedButton(
                onClick = { pendingDelete = true },
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.settings_app_explorer_detail_delete))
            }
        }

        Text(
            text = stringResource(R.string.settings_app_explorer_detail_screens, map.screens.size),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.semantics { heading() },
        )

        SettingsGroupCard {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (map.promptSummary.isNotBlank()) {
                    Text(
                        text = map.promptSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                map.screens.forEach { screen ->
                    val buttons = screen.elements.map { it.label }.take(8).joinToString(", ")
                    Text(
                        text = buildString {
                            append(screen.title.ifBlank { screen.id })
                            if (buttons.isNotBlank()) {
                                append("\n")
                                append(buttons)
                            }
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }

    if (pendingDelete) {
        AlertDialog(
            onDismissRequest = { pendingDelete = false },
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
                        pendingDelete = false
                        onDeleted()
                    },
                ) {
                    Text(stringResource(R.string.settings_app_explorer_delete_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = false }) {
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
