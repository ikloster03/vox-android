package ru.vox.assistant.ui.notes

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.vox.assistant.R
import ru.vox.assistant.ui.components.VoxCompactListStyle
import ru.vox.core.data.notes.NoteNotebook
import ru.vox.core.data.notes.VoxNote
import ru.vox.feature.notes.NotesNotebookFilter
import ru.vox.feature.notes.NotesPureWriterSelection

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotebooksBottomSheet(
    notebooks: List<NoteNotebook>,
    notes: List<VoxNote>,
    selected: NotesNotebookFilter,
    onSelect: (NotesNotebookFilter) -> Unit,
    onAddNotebook: () -> Unit,
    onRenameNotebook: (NoteNotebook) -> Unit,
    onDeleteNotebook: (NoteNotebook) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(modifier = Modifier.width(48.dp))
                Text(
                    text = stringResource(R.string.notes_notebooks_sheet_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                )
                val addA11y = stringResource(R.string.notes_notebook_add_a11y)
                IconButton(
                    onClick = onAddNotebook,
                    modifier = Modifier
                        .size(48.dp)
                        .semantics {
                            contentDescription = addA11y
                            role = Role.Button
                        },
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(8.dp),
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            AllNotebooksPill(
                selected = selected is NotesNotebookFilter.All,
                onClick = {
                    onSelect(NotesNotebookFilter.All)
                    onDismiss()
                },
            )
            Spacer(modifier = Modifier.height(12.dp))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 4.dp),
                ) {
                    notebooks.forEach { notebook ->
                        val count = NotesPureWriterSelection.noteCountForNotebook(
                            notes,
                            notebook.id,
                        )
                        val isSelected =
                            (selected as? NotesNotebookFilter.Notebook)?.id == notebook.id
                        NotebookSheetRow(
                            notebook = notebook,
                            noteCount = count,
                            selected = isSelected,
                            onSelect = {
                                onSelect(NotesNotebookFilter.Notebook(notebook.id))
                                onDismiss()
                            },
                            onRename = { onRenameNotebook(notebook) },
                            onDelete = { onDeleteNotebook(notebook) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AllNotebooksPill(selected: Boolean, onClick: () -> Unit) {
    val a11y = stringResource(R.string.notes_filter_all_a11y)
    val selectedState = if (selected) {
        stringResource(R.string.notes_preserve_on)
    } else {
        stringResource(R.string.notes_preserve_off)
    }
    Surface(
        shape = RoundedCornerShape(percent = 50),
        color = if (selected) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        modifier = Modifier
            .defaultMinSize(minHeight = VoxCompactListStyle.MIN_TOUCH_DP.dp)
            .clip(RoundedCornerShape(percent = 50))
            .clickable(onClick = onClick)
            .semantics {
                role = Role.Button
                contentDescription = a11y
                stateDescription = selectedState
            },
    ) {
        Text(
            text = stringResource(R.string.notes_notebooks_all),
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun NotebookSheetRow(
    notebook: NoteNotebook,
    noteCount: Int,
    selected: Boolean,
    onSelect: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    var menuOpen by remember { mutableStateOf(false) }
    val a11y = if (selected) {
        context.getString(R.string.notes_notebook_row_selected_a11y, notebook.name, noteCount)
    } else {
        context.getString(R.string.notes_notebook_row_a11y, notebook.name, noteCount)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = VoxCompactListStyle.MIN_TOUCH_DP.dp)
            .background(
                if (selected) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
            )
            .clickable(onClick = onSelect)
            .semantics {
                role = Role.Button
                contentDescription = a11y
            }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.MenuBook,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = notebook.name,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = noteCount.toString(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        IconButton(
            onClick = { menuOpen = true },
            modifier = Modifier.semantics {
                contentDescription = context.getString(
                    R.string.notes_notebook_delete_a11y,
                    notebook.name,
                )
            },
        ) {
            Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.notes_notebook_rename)) },
                    onClick = {
                        menuOpen = false
                        onRename()
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.notes_notebook_delete)) },
                    onClick = {
                        menuOpen = false
                        onDelete()
                    },
                )
            }
        }
    }
}
