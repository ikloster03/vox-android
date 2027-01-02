package ru.vox.assistant.ui.notes

import android.widget.Toast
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
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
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
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ru.vox.assistant.R
import ru.vox.assistant.VoxApp
import ru.vox.assistant.ui.components.VoxCompactListStyle
import ru.vox.assistant.ui.navigation.SettingsSubScreenScaffold
import ru.vox.assistant.ui.navigation.VoxNavigation
import ru.vox.core.data.notes.NoteFragmentHelper
import ru.vox.core.data.notes.NotePatch
import ru.vox.core.data.notes.OptionalBool
import ru.vox.core.data.notes.OptionalNoteString
import ru.vox.core.data.notes.OptionalNotebookRef

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoxNoteEditorScreen(noteId: String?, onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as VoxApp
    val store = remember { app.voxNotesStore }
    val scope = rememberCoroutineScope()
    val notebooks by store.notebooks.collectAsState()
    val notes by store.notes.collectAsState()

    val isCreate = noteId.isNullOrBlank() || noteId == VoxNavigation.NEW_ITEM_ID
    val existing = if (isCreate) {
        null
    } else {
        noteId?.toLongOrNull()?.let { id -> notes.firstOrNull { it.id == id } }
    }

    var fieldTitle by remember(existing?.id) { mutableStateOf(existing?.title.orEmpty()) }
    var fieldContent by remember(existing?.id) { mutableStateOf(existing?.content.orEmpty()) }
    var fieldNotebookId by remember(existing?.id) { mutableStateOf(existing?.notebookId) }
    var fieldPreserve by remember(existing?.id) {
        mutableStateOf(existing?.preserveOriginalText == true)
    }
    var notebookMenuExpanded by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf(false) }
    var cursorParagraph by remember(existing?.id) { mutableStateOf(1) }

    val screenTitle = if (isCreate) {
        stringResource(R.string.notes_dialog_add_title)
    } else {
        stringResource(R.string.notes_dialog_edit_title)
    }
    val selectedNotebookName = fieldNotebookId?.let { id ->
        notebooks.firstOrNull { it.id == id }?.name
    }.orEmpty().ifBlank { stringResource(R.string.notes_notebook_none) }

    val paragraphs = remember(fieldContent) { NoteFragmentHelper.paragraphs(fieldContent) }
    val currentParagraph = paragraphs.firstOrNull { it.index == cursorParagraph }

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
                value = fieldTitle,
                onValueChange = { fieldTitle = it },
                label = { Text(stringResource(R.string.notes_field_title)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics {
                        contentDescription = context.getString(R.string.notes_field_title)
                    },
            )
            ExposedDropdownMenuBox(
                expanded = notebookMenuExpanded,
                onExpandedChange = { notebookMenuExpanded = it },
            ) {
                OutlinedTextField(
                    value = selectedNotebookName,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text(stringResource(R.string.notes_field_notebook)) },
                    trailingIcon = {
                        ExposedDropdownMenuDefaults.TrailingIcon(expanded = notebookMenuExpanded)
                    },
                    modifier = Modifier
                        .menuAnchor()
                        .fillMaxWidth()
                        .semantics {
                            contentDescription = context.getString(R.string.notes_field_notebook)
                        },
                )
                ExposedDropdownMenu(
                    expanded = notebookMenuExpanded,
                    onDismissRequest = { notebookMenuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.notes_notebook_none)) },
                        onClick = {
                            fieldNotebookId = null
                            notebookMenuExpanded = false
                        },
                    )
                    notebooks.forEach { notebook ->
                        DropdownMenuItem(
                            text = { Text(notebook.name) },
                            onClick = {
                                fieldNotebookId = notebook.id
                                notebookMenuExpanded = false
                            },
                        )
                    }
                }
            }
            OutlinedTextField(
                value = fieldContent,
                onValueChange = { fieldContent = it },
                label = { Text(stringResource(R.string.notes_field_content)) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 180.dp)
                    .semantics {
                        contentDescription = context.getString(R.string.notes_field_content)
                    },
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                val preserveA11y = stringResource(R.string.notes_preserve_a11y)
                val preserveState = if (fieldPreserve) {
                    stringResource(R.string.notes_preserve_on)
                } else {
                    stringResource(R.string.notes_preserve_off)
                }
                Text(
                    text = stringResource(R.string.notes_field_preserve),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = fieldPreserve,
                    onCheckedChange = { fieldPreserve = it },
                    modifier = Modifier.semantics {
                        contentDescription = preserveA11y
                        stateDescription = preserveState
                    },
                )
            }

            Text(
                text = stringResource(
                    R.string.notes_fragment_status,
                    cursorParagraph,
                    paragraphs.size.coerceAtLeast(0),
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.semantics {
                    contentDescription = context.getString(
                        R.string.notes_fragment_status,
                        cursorParagraph,
                        paragraphs.size.coerceAtLeast(0),
                    )
                },
            )
            if (currentParagraph != null) {
                Text(
                    text = currentParagraph.text.take(200),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        cursorParagraph =
                            NoteFragmentHelper.prevIndex(fieldContent, cursorParagraph)
                    },
                    modifier = Modifier.semantics {
                        contentDescription = context.getString(R.string.notes_fragment_prev_a11y)
                    },
                ) {
                    Text(stringResource(R.string.notes_fragment_prev))
                }
                OutlinedButton(
                    onClick = {
                        cursorParagraph =
                            NoteFragmentHelper.nextIndex(fieldContent, cursorParagraph)
                    },
                    modifier = Modifier.semantics {
                        contentDescription = context.getString(R.string.notes_fragment_next_a11y)
                    },
                ) {
                    Text(stringResource(R.string.notes_fragment_next))
                }
            }

            Button(
                onClick = {
                    val title = fieldTitle.trim()
                    if (title.isEmpty()) {
                        Toast.makeText(
                            context,
                            context.getString(R.string.notes_title_required),
                            Toast.LENGTH_SHORT,
                        ).show()
                        return@Button
                    }
                    val existingId = existing?.id
                    scope.launch {
                        if (isCreate) {
                            store.createNote(
                                title = title,
                                content = fieldContent,
                                notebookId = fieldNotebookId,
                                preserveOriginalText = fieldPreserve,
                            )
                            Toast.makeText(
                                context,
                                context.getString(R.string.notes_announced_created, title),
                                Toast.LENGTH_SHORT,
                            ).show()
                        } else {
                            val id = existingId ?: return@launch
                            store.updateNote(
                                id,
                                NotePatch(
                                    title = title,
                                    content = OptionalNoteString(fieldContent),
                                    notebook = OptionalNotebookRef(fieldNotebookId),
                                    preserveOriginalText = OptionalBool(fieldPreserve),
                                ),
                            )
                        }
                        onBack()
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics {
                        contentDescription = context.getString(R.string.notes_save)
                    },
            ) {
                Text(stringResource(R.string.notes_save))
            }

            if (!isCreate && existing != null) {
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            shareNoteAsTxt(
                                context,
                                existing.copy(
                                    title = fieldTitle.ifBlank { existing.title },
                                    content = fieldContent,
                                    notebookId = fieldNotebookId,
                                    notebookName = fieldNotebookId?.let { id ->
                                        notebooks.firstOrNull { it.id == id }?.name
                                    },
                                    preserveOriginalText = fieldPreserve,
                                ),
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            contentDescription = context.getString(
                                R.string.notes_share_a11y,
                                existing.title,
                            )
                        },
                ) {
                    Text(stringResource(R.string.notes_share))
                }
                OutlinedButton(
                    onClick = { pendingDelete = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            contentDescription = context.getString(
                                R.string.notes_delete_a11y,
                                existing.title,
                            )
                        },
                ) {
                    Text(stringResource(R.string.notes_delete))
                }
            }
        }
    }

    if (pendingDelete && existing != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = false },
            title = { Text(stringResource(R.string.notes_delete_confirm_title)) },
            text = {
                Text(stringResource(R.string.notes_delete_confirm_body, existing.title))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            store.deleteNote(existing.id)
                            Toast.makeText(
                                context,
                                context.getString(
                                    R.string.notes_announced_deleted,
                                    existing.title,
                                ),
                                Toast.LENGTH_SHORT,
                            ).show()
                            pendingDelete = false
                            onBack()
                        }
                    },
                ) {
                    Text(stringResource(R.string.notes_delete_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = false }) {
                    Text(stringResource(R.string.notes_cancel))
                }
            },
        )
    }
}
