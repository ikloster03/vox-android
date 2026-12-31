package ru.vox.assistant.ui.memory

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ru.vox.assistant.R
import ru.vox.assistant.VoxApp
import ru.vox.assistant.ui.common.storageReady
import ru.vox.assistant.ui.components.VoxCompactListStyle
import ru.vox.assistant.ui.navigation.SettingsSubScreenScaffold

@Suppress("LongMethod")
@Composable
fun ActionRecipeDetailScreen(recipeId: String?, onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as VoxApp
    val store = remember { app.actionMemoryStore }
    if (!storageReady(store.loadState, store::load)) return
    val scope = rememberCoroutineScope()
    val recipes by store.recipes.collectAsState()
    val existing = recipes.firstOrNull { it.id == recipeId }

    if (existing == null) {
        SettingsSubScreenScaffold(
            title = stringResource(R.string.memory_action_detail_title),
            onBack = onBack,
        ) { padding ->
            Text(
                text = stringResource(R.string.memory_action_missing),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(padding)
                    .padding(horizontal = VoxCompactListStyle.SCREEN_HORIZONTAL_DP.dp),
            )
        }
        return
    }

    var fieldTitle by remember(existing.id, existing.title) {
        mutableStateOf(existing.title)
    }
    var pendingDelete by remember { mutableStateOf(false) }

    SettingsSubScreenScaffold(
        title = stringResource(R.string.memory_action_detail_title),
        onBack = onBack,
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = VoxCompactListStyle.SCREEN_HORIZONTAL_DP.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = fieldTitle,
                onValueChange = { fieldTitle = it },
                label = { Text(stringResource(R.string.memory_action_name)) },
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = "Название сценария действия" },
                singleLine = true,
            )

            TextButton(
                onClick = {
                    val cleaned = fieldTitle.trim()
                    if (cleaned.isNotEmpty()) {
                        scope.launch { store.rename(existing.id, cleaned) }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .semantics { contentDescription = "Сохранить название сценария" },
            ) {
                Text(stringResource(R.string.memory_save))
            }

            val appLabel = existing.appLabel.ifBlank { existing.packageName.ifBlank { "—" } }
            Text(
                text = stringResource(R.string.memory_action_app, appLabel),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Text(
                text = stringResource(
                    R.string.memory_action_status,
                    MemoryListFormatting.enabledStatusLabel(existing),
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.semantics {
                    contentDescription =
                        "Статус авто-прогона: ${MemoryListFormatting.enabledStatusLabel(existing)}"
                },
            )

            Text(
                text = stringResource(R.string.memory_action_stats_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = MemoryListFormatting.actionStatsLine(existing),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Text(
                text = stringResource(R.string.memory_action_slots_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = MemoryListFormatting.actionSlotsLine(existing),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .semantics(mergeDescendants = true) {
                        contentDescription = if (existing.enabled) {
                            "Авто-прогон включён"
                        } else {
                            "Авто-прогон выключен"
                        }
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.memory_action_autorun),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = existing.enabled,
                    onCheckedChange = { enabled ->
                        scope.launch { store.setEnabled(existing.id, enabled) }
                    },
                )
            }

            Text(
                text = stringResource(R.string.memory_action_steps_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )

            if (existing.steps.isEmpty()) {
                Text(
                    text = stringResource(R.string.memory_action_steps_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                existing.steps
                    .sortedBy { it.ordinal }
                    .forEach { step ->
                        Text(
                            text = MemoryListFormatting.stepLabel(
                                ordinal = step.ordinal,
                                humanLabel = step.humanLabel,
                                actionType = step.actionType,
                            ),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(vertical = 4.dp),
                        )
                    }
            }

            OutlinedButton(
                onClick = { pendingDelete = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .semantics {
                        contentDescription =
                            "Удалить сценарий ${MemoryListFormatting.actionTitle(existing)}"
                    },
            ) {
                Text(stringResource(R.string.chat_memory_delete))
            }
        }
    }

    if (pendingDelete) {
        ActionDeleteConfirmDialog(
            recipe = existing,
            onDismiss = { pendingDelete = false },
            onConfirm = {
                scope.launch { store.deleteById(existing.id) }
                pendingDelete = false
                onBack()
            },
        )
    }
}
