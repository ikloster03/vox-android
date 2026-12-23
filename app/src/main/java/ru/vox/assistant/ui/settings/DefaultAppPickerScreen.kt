package ru.vox.assistant.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ru.vox.assistant.R
import ru.vox.assistant.VoxApp
import ru.vox.assistant.data.defaultapps.DefaultAppCategory
import ru.vox.assistant.data.defaultapps.DefaultAppSelection
import ru.vox.assistant.device.CatalogApp
import ru.vox.assistant.device.InstalledAppsCatalog
import ru.vox.assistant.ui.components.CompactListRow

@Composable
fun DefaultAppPickerScreen(
    categoryId: String,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val app = remember { context.applicationContext as VoxApp }
    val store = remember { app.defaultAppsStore }
    val catalog = remember { InstalledAppsCatalog.fromContext(context) }
    val category = remember(categoryId) {
        DefaultAppCategory.fromId(categoryId) ?: DefaultAppCategory.MESSENGER
    }
    val selections by store.selections.collectAsState()
    val installed = remember { catalog.installedPackageNames() }
    val current = store.resolve(category, installed, clearStale = true)
        ?: selections[category]
    var query by remember { mutableStateOf("") }

    val allApps = remember { catalog.allLaunchableSorted() }
    val recommended = remember(category) { catalog.recommendedFor(category) }
    val recommendedPkgs = remember(recommended) {
        recommended.map { it.packageName.lowercase() }.toSet()
    }
    val filteredAll = remember(query, allApps) { catalog.search(query, allApps) }
    val filteredRecommended = remember(query, recommended) {
        catalog.search(query, recommended)
    }
    val otherApps = remember(filteredAll, recommendedPkgs) {
        filteredAll.filterNot { it.packageName.lowercase() in recommendedPkgs }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(SettingsChrome.ScreenContentPadding),
        verticalArrangement = Arrangement.spacedBy(SettingsChrome.GROUP_SPACING_DP.dp),
    ) {
        Text(
            text = stringResource(category.labelRes),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.semantics { heading() },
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
            val noneSelected = current == null
            val noneTitle = stringResource(R.string.default_apps_not_selected)
            val noneSubtitle = stringResource(R.string.default_apps_system_default_hint)
            CompactListRow(
                title = noneTitle,
                subtitle = noneSubtitle,
                onClick = {
                    store.clear(category)
                    onDone()
                },
                rowContentDescription = stringResource(
                    R.string.default_apps_option_a11y,
                    noneTitle,
                    if (noneSelected) {
                        stringResource(R.string.default_apps_selected_mark)
                    } else {
                        noneSubtitle
                    },
                ),
                modifier = Modifier.semantics {
                    role = Role.Button
                    selected = noneSelected
                },
                trailing = {
                    if (noneSelected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                },
            )
        }

        if (filteredRecommended.isNotEmpty()) {
            SectionLabel(stringResource(R.string.default_apps_section_recommended))
            SettingsGroupCard {
                filteredRecommended.forEach { appItem ->
                    AppOptionRow(
                        app = appItem,
                        selected = current?.packageName.equals(appItem.packageName, ignoreCase = true),
                        onSelect = {
                            store.set(
                                category,
                                DefaultAppSelection(
                                    packageName = appItem.packageName,
                                    appLabel = appItem.label,
                                ),
                            )
                            onDone()
                        },
                    )
                }
            }
        }

        SectionLabel(stringResource(R.string.default_apps_section_all))
        SettingsGroupCard {
            if (otherApps.isEmpty() && filteredRecommended.isEmpty()) {
                Text(
                    text = stringResource(R.string.default_apps_search_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            } else {
                // When search is empty, show full list under «Все»; recommended already above.
                val list = if (query.isBlank()) {
                    allApps.filterNot { it.packageName.lowercase() in recommendedPkgs }
                } else {
                    otherApps
                }
                list.forEach { appItem ->
                    AppOptionRow(
                        app = appItem,
                        selected = current?.packageName.equals(appItem.packageName, ignoreCase = true),
                        onSelect = {
                            store.set(
                                category,
                                DefaultAppSelection(
                                    packageName = appItem.packageName,
                                    appLabel = appItem.label,
                                ),
                            )
                            onDone()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .padding(start = 4.dp, top = 4.dp)
            .semantics { heading() },
    )
}

@Composable
private fun AppOptionRow(
    app: CatalogApp,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    val selectedMark = stringResource(R.string.default_apps_selected_mark)
    val subtitle = if (selected) selectedMark else app.packageName
    CompactListRow(
        title = app.label,
        subtitle = subtitle,
        onClick = onSelect,
        rowContentDescription = stringResource(
            R.string.default_apps_option_a11y,
            app.label,
            subtitle,
        ),
        modifier = Modifier.semantics {
            role = Role.Button
            this.selected = selected
        },
        trailing = {
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        },
    )
}
