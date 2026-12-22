package ru.vox.assistant.ui.memory

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ru.vox.assistant.R
import ru.vox.assistant.VoxApp
import ru.vox.assistant.data.MemoryFact
import ru.vox.assistant.ui.settings.SettingsChrome

@Composable
fun MemoryScreen() {
    val context = LocalContext.current
    val app = context.applicationContext as VoxApp
    val memory = remember { app.chatMemoryStore }
    val facts by memory.facts.collectAsState()

    var newFact by remember { mutableStateOf("") }
    var pendingDelete by remember { mutableStateOf<MemoryFact?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp)
            .padding(bottom = SettingsChrome.BOTTOM_CLEARANCE_DP.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = stringResource(R.string.memory_title),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = stringResource(R.string.memory_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Card(
            shape = SettingsChrome.CardShape,
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = "Добавление нового факта памяти" },
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = newFact,
                    onValueChange = { newFact = it },
                    label = { Text(stringResource(R.string.chat_memory_add_hint)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "Поле нового факта памяти" },
                )
                Button(
                    onClick = {
                        val text = newFact.trim()
                        if (text.isNotEmpty()) {
                            memory.addFact(text)
                            newFact = ""
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .semantics { contentDescription = "Добавить факт в память" },
                ) {
                    Text(stringResource(R.string.chat_memory_add))
                }
            }
        }

        if (facts.isEmpty()) {
            Text(
                text = stringResource(R.string.chat_memory_empty),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.semantics {
                    contentDescription = "Память пуста. Сохранённых фактов пока нет"
                },
            )
        } else {
            facts.forEach { fact ->
                MemoryFactCard(
                    fact = fact,
                    onDelete = { pendingDelete = fact },
                )
            }
        }
    }

    pendingDelete?.let { fact ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.memory_delete_confirm_title)) },
            text = {
                Text(stringResource(R.string.memory_delete_confirm_body, fact.text))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        memory.deleteFactById(fact.id)
                        pendingDelete = null
                    },
                    modifier = Modifier.semantics {
                        contentDescription = "Подтвердить удаление факта ${fact.text}"
                    },
                ) {
                    Text(stringResource(R.string.memory_delete_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingDelete = null },
                    modifier = Modifier.semantics {
                        contentDescription = "Отменить удаление факта"
                    },
                ) {
                    Text(stringResource(R.string.memory_cancel))
                }
            },
        )
    }
}

@Composable
private fun MemoryFactCard(
    fact: MemoryFact,
    onDelete: () -> Unit,
) {
    Card(
        shape = SettingsChrome.CardShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                contentDescription = "Факт памяти: ${fact.text}"
            },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = fact.text,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onDelete,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .semantics {
                        contentDescription = "Удалить факт: ${fact.text}"
                    },
            ) {
                Text(stringResource(R.string.chat_memory_delete))
            }
        }
    }
}
