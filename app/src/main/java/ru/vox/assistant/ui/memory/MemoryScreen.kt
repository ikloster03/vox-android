package ru.vox.assistant.ui.memory

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ru.vox.assistant.R
import ru.vox.assistant.VoxApp
import ru.vox.assistant.data.ActionRecipe
import ru.vox.assistant.data.MemoryFact
import ru.vox.assistant.ui.components.VoxAbovePillFab
import ru.vox.assistant.ui.components.VoxCompactListStyle
import ru.vox.assistant.ui.navigation.SettingsSubScreenScaffold

@Composable
fun MemoryScreen(
    onBack: () -> Unit,
    onOpenFact: (factId: String) -> Unit,
    onCreateFact: () -> Unit,
    onOpenAction: (recipeId: String) -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as VoxApp
    val memory = remember { app.chatMemoryStore }
    val actions = remember { app.actionMemoryStore }
    val facts by memory.facts.collectAsState()
    val recipes by actions.recipes.collectAsState()

    var subsection by remember { mutableStateOf(MemorySubsection.FACTS) }
    var pendingDeleteFact by remember { mutableStateOf<MemoryFact?>(null) }
    var pendingDeleteRecipe by remember { mutableStateOf<ActionRecipe?>(null) }

    SettingsSubScreenScaffold(
        title = stringResource(R.string.memory_title),
        onBack = onBack,
    ) { scaffoldPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(scaffoldPadding)
                .navigationBarsPadding(),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = VoxCompactListStyle.SCREEN_HORIZONTAL_DP.dp,
                    end = VoxCompactListStyle.SCREEN_HORIZONTAL_DP.dp,
                    top = 8.dp,
                    bottom = if (subsection == MemorySubsection.FACTS) {
                        VoxCompactListStyle.LIST_FAB_CLEARANCE_DP.dp
                    } else {
                        VoxCompactListStyle.SCREEN_TOP_DP.dp
                    },
                ),
                verticalArrangement = Arrangement.spacedBy(VoxCompactListStyle.ROW_SPACING_DP.dp),
            ) {
                item {
                    Text(
                        text = stringResource(
                            if (subsection == MemorySubsection.FACTS) {
                                R.string.memory_hint
                            } else {
                                R.string.memory_actions_hint
                            },
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                }
                item {
                    MemorySubsectionTabs(
                        selected = subsection,
                        onSelect = { subsection = it },
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }

                when (subsection) {
                    MemorySubsection.FACTS -> {
                        if (facts.isEmpty()) {
                            item {
                                Text(
                                    text = stringResource(R.string.chat_memory_empty),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.semantics {
                                        contentDescription =
                                            "Память пуста. Сохранённых фактов пока нет"
                                    },
                                )
                            }
                        } else {
                            items(facts, key = { it.id }) { fact ->
                                MemoryFactRow(
                                    fact = fact,
                                    onOpen = { onOpenFact(fact.id) },
                                    onDelete = { pendingDeleteFact = fact },
                                )
                            }
                        }
                    }
                    MemorySubsection.ACTIONS -> {
                        if (recipes.isEmpty()) {
                            item {
                                Text(
                                    text = stringResource(R.string.memory_actions_empty),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.semantics {
                                        contentDescription =
                                            "Действий пока нет. Сценарии появятся автоматически"
                                    },
                                )
                            }
                        } else {
                            items(recipes, key = { it.id }) { recipe ->
                                ActionRecipeRow(
                                    recipe = recipe,
                                    onOpen = { onOpenAction(recipe.id) },
                                    onDelete = { pendingDeleteRecipe = recipe },
                                )
                            }
                        }
                    }
                }
            }

            if (subsection == MemorySubsection.FACTS) {
                VoxAbovePillFab(
                    onClick = onCreateFact,
                    contentDescription = stringResource(R.string.memory_add_fab_a11y),
                    modifier = Modifier.align(Alignment.BottomEnd),
                )
            }
        }
    }

    pendingDeleteFact?.let { fact ->
        MemoryDeleteConfirmDialog(
            fact = fact,
            onDismiss = { pendingDeleteFact = null },
            onConfirm = {
                memory.deleteFactById(fact.id)
                pendingDeleteFact = null
            },
        )
    }

    pendingDeleteRecipe?.let { recipe ->
        ActionDeleteConfirmDialog(
            recipe = recipe,
            onDismiss = { pendingDeleteRecipe = null },
            onConfirm = {
                actions.deleteById(recipe.id)
                pendingDeleteRecipe = null
            },
        )
    }
}

@Composable
internal fun MemoryDeleteConfirmDialog(
    fact: MemoryFact,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.memory_delete_confirm_title)) },
        text = {
            Text(stringResource(R.string.memory_delete_confirm_body, fact.text))
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                modifier = Modifier.semantics {
                    contentDescription = "Подтвердить удаление факта ${fact.text}"
                },
            ) {
                Text(stringResource(R.string.memory_delete_confirm))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.semantics {
                    contentDescription = "Отменить удаление факта"
                },
            ) {
                Text(stringResource(R.string.memory_cancel))
            }
        },
    )
}

@Composable
internal fun ActionDeleteConfirmDialog(
    recipe: ActionRecipe,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val title = MemoryListFormatting.actionTitle(recipe)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.memory_action_delete_confirm_title)) },
        text = {
            Text(stringResource(R.string.memory_action_delete_confirm_body, title))
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                modifier = Modifier.semantics {
                    contentDescription = "Подтвердить удаление сценария $title"
                },
            ) {
                Text(stringResource(R.string.memory_delete_confirm))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.semantics {
                    contentDescription = "Отменить удаление сценария"
                },
            ) {
                Text(stringResource(R.string.memory_cancel))
            }
        },
    )
}
