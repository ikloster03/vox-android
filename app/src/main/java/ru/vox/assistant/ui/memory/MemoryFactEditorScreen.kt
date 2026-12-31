package ru.vox.assistant.ui.memory

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ru.vox.assistant.R
import ru.vox.assistant.VoxApp
import ru.vox.assistant.data.MemoryFact
import ru.vox.assistant.data.MemoryFactCategory
import ru.vox.assistant.data.MemoryFactSource
import ru.vox.assistant.ui.common.storageReady
import ru.vox.assistant.ui.components.VoxCompactListStyle
import ru.vox.assistant.ui.navigation.SettingsSubScreenScaffold
import ru.vox.assistant.ui.navigation.VoxNavigation

@Suppress("LongMethod")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoryFactEditorScreen(factId: String?, onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as VoxApp
    val memory = remember { app.chatMemoryStore }
    if (!storageReady(memory.loadState, memory::load)) return
    val scope = rememberCoroutineScope()
    val facts by memory.facts.collectAsState()

    val isCreate = factId.isNullOrBlank() || factId == VoxNavigation.NEW_ITEM_ID
    val existing: MemoryFact? = if (isCreate) null else facts.firstOrNull { it.id == factId }

    var fieldText by remember(existing?.id) {
        mutableStateOf(existing?.text.orEmpty())
    }
    var category by remember(existing?.id) {
        mutableStateOf(existing?.category ?: MemoryFactCategory.OTHER)
    }
    var categoryExpanded by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf(false) }

    val screenTitle = if (isCreate) {
        stringResource(R.string.memory_dialog_add_title)
    } else {
        stringResource(R.string.memory_dialog_edit_title)
    }

    SettingsSubScreenScaffold(
        title = screenTitle,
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
                value = fieldText,
                onValueChange = { fieldText = it },
                label = { Text(stringResource(R.string.chat_memory_add_hint)) },
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = "Текст факта памяти" },
                minLines = 4,
            )

            ExposedDropdownMenuBox(
                expanded = categoryExpanded,
                onExpandedChange = { categoryExpanded = it },
            ) {
                OutlinedTextField(
                    value = MemoryListFormatting.categoryLabel(category) { id ->
                        context.getString(id)
                    },
                    onValueChange = {},
                    readOnly = true,
                    label = { Text(stringResource(R.string.memory_fact_category)) },
                    trailingIcon = {
                        ExposedDropdownMenuDefaults.TrailingIcon(expanded = categoryExpanded)
                    },
                    modifier = Modifier
                        .menuAnchor()
                        .fillMaxWidth()
                        .semantics { contentDescription = "Категория факта памяти" },
                )
                ExposedDropdownMenu(
                    expanded = categoryExpanded,
                    onDismissRequest = { categoryExpanded = false },
                ) {
                    MemoryFactCategory.entries.forEach { option ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    MemoryListFormatting.categoryLabel(option) { id ->
                                        context.getString(id)
                                    },
                                )
                            },
                            onClick = {
                                category = option
                                categoryExpanded = false
                            },
                            modifier = Modifier.semantics {
                                contentDescription =
                                    MemoryListFormatting.categoryLabel(option) { id ->
                                        context.getString(id)
                                    }
                            },
                        )
                    }
                }
            }

            Button(
                onClick = {
                    val text = fieldText.trim()
                    if (text.isEmpty()) return@Button
                    scope.launch {
                        if (isCreate) {
                            memory.addFact(
                                text = text,
                                category = category,
                                source = MemoryFactSource.MANUAL,
                            )
                        } else if (existing != null) {
                            memory.editFact(
                                id = existing.id,
                                text = text,
                                category = category,
                            )
                        }
                        onBack()
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .semantics { contentDescription = "Сохранить факт памяти" },
            ) {
                Text(stringResource(R.string.memory_save))
            }

            if (!isCreate && existing != null) {
                OutlinedButton(
                    onClick = { pendingDelete = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .semantics {
                            contentDescription = "Удалить факт ${existing.text}"
                        },
                ) {
                    Text(stringResource(R.string.chat_memory_delete))
                }
            }
        }
    }

    if (pendingDelete && existing != null) {
        MemoryDeleteConfirmDialog(
            fact = existing,
            onDismiss = { pendingDelete = false },
            onConfirm = {
                scope.launch { memory.deleteFactById(existing.id) }
                pendingDelete = false
                onBack()
            },
        )
    }
}
