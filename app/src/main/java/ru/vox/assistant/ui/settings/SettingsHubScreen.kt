package ru.vox.assistant.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Api
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.PhonelinkSetup
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ru.vox.assistant.R
import ru.vox.assistant.ui.navigation.VoxNavigation

private data class SettingsHubItem(
    val route: String,
    val titleRes: Int,
    val subtitleRes: Int,
    val icon: ImageVector,
    val badgeColor: Color,
    val badgeContentColor: Color,
)

@Composable
fun SettingsHubScreen(
    onOpenDestination: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val items = listOf(
        SettingsHubItem(
            route = VoxNavigation.PERMISSIONS,
            titleRes = R.string.settings_permissions,
            subtitleRes = R.string.settings_permissions_hint,
            icon = Icons.Rounded.Security,
            badgeColor = scheme.primary,
            badgeContentColor = scheme.onPrimary,
        ),
        SettingsHubItem(
            route = VoxNavigation.SYSTEM_APIS,
            titleRes = R.string.settings_system_apis,
            subtitleRes = R.string.settings_system_apis_hint,
            icon = Icons.Rounded.Api,
            badgeColor = scheme.secondaryContainer,
            badgeContentColor = scheme.onSecondaryContainer,
        ),
        SettingsHubItem(
            route = VoxNavigation.APP_FUNCTIONS,
            titleRes = R.string.settings_app_functions,
            subtitleRes = R.string.settings_app_functions_hint,
            icon = Icons.Rounded.Widgets,
            badgeColor = scheme.primaryContainer,
            badgeContentColor = scheme.onPrimaryContainer,
        ),
        SettingsHubItem(
            route = VoxNavigation.MCP_SERVERS,
            titleRes = R.string.settings_mcp,
            subtitleRes = R.string.settings_mcp_hint,
            icon = Icons.Rounded.Extension,
            badgeColor = scheme.tertiaryContainer,
            badgeContentColor = scheme.onTertiaryContainer,
        ),
        SettingsHubItem(
            route = VoxNavigation.DEFAULT_APPS,
            titleRes = R.string.settings_default_apps,
            subtitleRes = R.string.settings_default_apps_hint,
            icon = Icons.Rounded.Apps,
            badgeColor = scheme.tertiary,
            badgeContentColor = scheme.onTertiary,
        ),
        SettingsHubItem(
            route = VoxNavigation.LANGUAGE,
            titleRes = R.string.settings_language,
            subtitleRes = R.string.settings_language_hint,
            icon = Icons.Rounded.Language,
            badgeColor = scheme.primaryContainer,
            badgeContentColor = scheme.onPrimaryContainer,
        ),
        SettingsHubItem(
            route = VoxNavigation.MODELS,
            titleRes = R.string.nav_models,
            subtitleRes = R.string.settings_models_hint,
            icon = Icons.Rounded.Storage,
            badgeColor = scheme.secondary,
            badgeContentColor = scheme.onSecondary,
        ),
        SettingsHubItem(
            route = VoxNavigation.LLM,
            titleRes = R.string.nav_llm,
            subtitleRes = R.string.settings_llm_hint,
            icon = Icons.Rounded.SmartToy,
            badgeColor = scheme.surfaceVariant,
            badgeContentColor = scheme.primary,
        ),
        SettingsHubItem(
            route = VoxNavigation.ON_DEVICE_LLM,
            titleRes = R.string.settings_on_device_llm,
            subtitleRes = R.string.settings_on_device_llm_hint,
            icon = Icons.Rounded.PhonelinkSetup,
            badgeColor = scheme.secondaryContainer,
            badgeContentColor = scheme.onSecondaryContainer,
        ),
        SettingsHubItem(
            route = VoxNavigation.TEST,
            titleRes = R.string.nav_test,
            subtitleRes = R.string.settings_test_hint,
            icon = Icons.Rounded.Science,
            badgeColor = scheme.outline,
            badgeContentColor = scheme.onSurface,
        ),
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(SettingsChrome.ScreenContentPadding),
        verticalArrangement = Arrangement.spacedBy(SettingsChrome.GROUP_SPACING_DP.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(R.string.nav_settings),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = stringResource(R.string.settings_hub_hint),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        SettingsGroupCard {
            items.forEachIndexed { index, item ->
                SettingsNavRow(
                    title = stringResource(item.titleRes),
                    subtitle = stringResource(item.subtitleRes),
                    icon = item.icon,
                    badgeColor = item.badgeColor,
                    badgeContentColor = item.badgeContentColor,
                    onClick = { onOpenDestination(item.route) },
                    showDividerBelow = index < items.lastIndex,
                )
            }
        }
    }
}
