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
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ru.vox.assistant.R
import ru.vox.assistant.VoxApp
import ru.vox.assistant.data.MemoryFact
import ru.vox.assistant.ui.components.VoxCompactListStyle
import ru.vox.assistant.ui.navigation.SettingsSubScreenScaffold
import ru.vox.assistant.ui.navigation.VoxNavigation

@Composable
fun MemoryFactEditorScreen(
    factId: String?,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as VoxApp
    val memory = remember { app.chatMemoryStore }
    val facts by memory.facts.collectAsState()

    val isCreate = factId.isNullOrBlank() || factId == VoxNavigation.NEW_ITEM_ID
    val existing: MemoryFact? = if (isCreate) null else facts.firstOrNull { it.id == factId }

    var fieldText by remember(existing?.id) {
        mutableStateOf(existing?.text.orEmpty())
    }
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

            Button(
                onClick = {
                    val text = fieldText.trim()
                    if (text.isEmpty()) return@Button
                    if (isCreate) {
                        memory.addFact(text)
                    } else if (existing != null) {
                        memory.editFact(existing.id, text)
                    }
                    onBack()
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
                memory.deleteFactById(existing.id)
                pendingDelete = false
                onBack()
            },
        )
    }
}
