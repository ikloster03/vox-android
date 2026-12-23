package ru.vox.assistant.ui.settings.explorer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import ru.vox.assistant.device.InstalledAppsCatalog
import ru.vox.assistant.ui.components.CompactListRow
import ru.vox.assistant.ui.settings.SettingsChrome
import ru.vox.assistant.ui.settings.SettingsGroupCard
import ru.vox.feature.a11y.explorer.ExplorerActionGuard

@Composable
fun AppExplorerPickerScreen(
    onStarted: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val app = remember { context.applicationContext as VoxApp }
    val session = remember { app.appExplorerSession }
    val catalog = remember { InstalledAppsCatalog.fromContext(context) }
    val allApps = remember { catalog.allLaunchableSorted() }
    var query by remember { mutableStateOf("") }
    val filtered = remember(query, allApps) { catalog.search(query, allApps) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(SettingsChrome.ScreenContentPadding),
        verticalArrangement = Arrangement.spacedBy(SettingsChrome.GROUP_SPACING_DP.dp),
    ) {
        Text(
            text = stringResource(R.string.settings_app_explorer_picker),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = stringResource(R.string.settings_app_explorer_picker_hint),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier
                .fillMaxWidth()
                .semantics {
                    contentDescription = context.getString(R.string.default_apps_search_a11y)
                },
            singleLine = true,
            label = { Text(stringResource(R.string.default_apps_search_hint)) },
        )

        SettingsGroupCard {
            if (filtered.isEmpty()) {
                Text(
                    text = stringResource(R.string.default_apps_search_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            } else {
                filtered.forEachIndexed { index, catalogApp ->
                    val blocked = ExplorerActionGuard.canExplorePackage(catalogApp.packageName) is
                        ExplorerActionGuard.Decision.Block
                    val subtitle = if (blocked) {
                        stringResource(R.string.settings_app_explorer_picker_blocked)
                    } else {
                        catalogApp.packageName
                    }
                    CompactListRow(
                        title = catalogApp.label,
                        subtitle = subtitle,
                        onClick = {
                            if (!blocked) {
                                session.start(catalogApp.packageName, catalogApp.label)
                                onStarted()
                            }
                        },
                        rowContentDescription = "${catalogApp.label}. $subtitle",
                    )
                    if (index < filtered.lastIndex) {
                        androidx.compose.material3.HorizontalDivider(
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
