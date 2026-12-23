package ru.vox.assistant.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ru.vox.assistant.R
import ru.vox.assistant.VoxApp
import ru.vox.assistant.i18n.AppLanguage
import ru.vox.assistant.i18n.AppLocaleController

@Composable
fun LanguageSettingsScreen(
    modifier: Modifier = Modifier,
) {
    val app = LocalContext.current.applicationContext as VoxApp
    val preference by app.languagePreferences.preference.collectAsState()
    val options = listOf(
        AppLanguage.SYSTEM to R.string.settings_language_system,
        AppLanguage.EN to R.string.settings_language_english,
        AppLanguage.RU to R.string.settings_language_russian,
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(SettingsChrome.ScreenContentPadding),
        verticalArrangement = Arrangement.spacedBy(SettingsChrome.GROUP_SPACING_DP.dp),
    ) {
        Text(
            text = stringResource(R.string.settings_language_hint),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        SettingsGroupCard {
            options.forEachIndexed { index, (language, titleRes) ->
                val title = stringResource(titleRes)
                val selected = preference == language
                val selectionLabel = stringResource(
                    if (selected) {
                        R.string.settings_language_selected
                    } else {
                        R.string.settings_language_not_selected
                    },
                )
                val a11y = stringResource(
                    R.string.settings_language_option_a11y,
                    title,
                    selectionLabel,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = SettingsChrome.MIN_TOUCH_DP.dp)
                        .clickable(
                            role = Role.RadioButton,
                            onClick = {
                                if (preference != language) {
                                    app.languagePreferences.setPreference(language)
                                    AppLocaleController.applyPreference(language)
                                    if (app.hasAgentSession()) {
                                        app.agentSession.applyTtsLanguage()
                                    }
                                }
                            },
                        )
                        .semantics(mergeDescendants = true) {
                            contentDescription = a11y
                            this.role = Role.RadioButton
                            this.selected = selected
                        }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    if (selected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                if (index < options.lastIndex) {
                    HorizontalDivider(
                        modifier = Modifier.padding(start = SettingsChrome.DIVIDER_INSET_DP.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                }
            }
        }
    }
}
