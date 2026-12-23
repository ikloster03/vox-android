package ru.vox.assistant.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ru.vox.assistant.R
import ru.vox.assistant.VoxApp
import ru.vox.assistant.data.defaultapps.DefaultAppCategory
import ru.vox.assistant.data.defaultapps.DefaultAppCategoryGroup
import ru.vox.assistant.data.defaultapps.DefaultAppSelection
import ru.vox.assistant.device.InstalledAppsCatalog
import ru.vox.assistant.ui.components.CompactListRow
import ru.vox.assistant.ui.navigation.VoxNavigation

@Composable
fun DefaultAppsScreen(
    onOpenCategory: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val app = remember { context.applicationContext as VoxApp }
    val store = remember { app.defaultAppsStore }
    val catalog = remember { InstalledAppsCatalog.fromContext(context) }
    val selections by store.selections.collectAsState()
    val installed = remember { catalog.installedPackageNames() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(SettingsChrome.ScreenContentPadding),
        verticalArrangement = Arrangement.spacedBy(SettingsChrome.GROUP_SPACING_DP.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(R.string.settings_default_apps),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = stringResource(R.string.settings_default_apps_screen_hint),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        DefaultAppCategoryGroup.entries.forEach { group ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(group.labelRes),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(start = 4.dp)
                        .semantics { heading() },
                )
                SettingsGroupCard {
                    group.categories.forEach { category ->
                        CategoryRow(
                            category = category,
                            subtitle = categorySubtitle(
                                category = category,
                                selections = selections,
                                installed = installed,
                            ),
                            onOpenCategory = onOpenCategory,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun categorySubtitle(
    category: DefaultAppCategory,
    selections: Map<DefaultAppCategory, DefaultAppSelection>,
    installed: Set<String>,
): String {
    val stored = selections[category]
    val effective = stored?.takeIf {
        installed.contains(it.packageName.lowercase())
    }
    return if (effective != null) {
        effective.appLabel
    } else {
        stringResource(R.string.default_apps_not_selected)
    }
}

@Composable
private fun CategoryRow(
    category: DefaultAppCategory,
    subtitle: String,
    onOpenCategory: (String) -> Unit,
) {
    val title = stringResource(category.labelRes)
    val a11y = stringResource(
        R.string.default_apps_category_a11y,
        title,
        subtitle,
    )
    CompactListRow(
        title = title,
        subtitle = subtitle,
        onClick = {
            onOpenCategory(VoxNavigation.defaultAppPickerRoute(category.id))
        },
        rowContentDescription = a11y,
        trailing = {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    )
}
