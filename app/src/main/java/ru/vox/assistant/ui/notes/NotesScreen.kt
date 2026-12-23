package ru.vox.assistant.ui.notes

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.core.content.FileProvider
import ru.vox.assistant.R
import ru.vox.assistant.VoxApp
import ru.vox.assistant.ui.components.VoxAbovePillFab
import ru.vox.assistant.ui.components.VoxCompactListStyle
import ru.vox.core.data.notes.NoteListFilter
import ru.vox.core.data.notes.NoteNotebook
import ru.vox.core.data.notes.NoteTxtExporter
import ru.vox.core.data.notes.VoxNote

private sealed class NotebookFilter {
    data object All : NotebookFilter()
    data object Unassigned : NotebookFilter()
    data class Notebook(val notebook: NoteNotebook) : NotebookFilter()
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun NotesScreen(
    onOpenNote: (noteId: String) -> Unit,
    onCreateNote: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as VoxApp
    val store = remember { app.voxNotesStore }
    val allNotes by store.notes.collectAsState()
    val notebooks by store.notebooks.collectAsState()

    var filter by remember { mutableStateOf<NotebookFilter>(NotebookFilter.All) }
    var query by remember { mutableStateOf("") }
    var pendingDelete by remember { mutableStateOf<VoxNote?>(null) }
    var showAddNotebook by remember { mutableStateOf(false) }
    var newNotebookName by remember { mutableStateOf("") }

    val listFilter = when (val f = filter) {
        NotebookFilter.All -> NoteListFilter(query = query.ifBlank { null })
        NotebookFilter.Unassigned -> NoteListFilter(
            unassignedOnly = true,
            query = query.ifBlank { null },
        )
        is NotebookFilter.Notebook -> NoteListFilter(
            notebookId = f.notebook.id,
            query = query.ifBlank { null },
        )
    }
    val visible = remember(allNotes, filter, query) {
        store.listNotes(listFilter)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.nav_notes)) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                ),
            )
        },
        floatingActionButton = {
            VoxAbovePillFab(
                onClick = onCreateNote,
                contentDescription = stringResource(R.string.notes_add_fab_a11y),
            )
        },
    ) { scaffoldPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(scaffoldPadding)
                .navigationBarsPadding(),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                NotebookChipsRow(
                    notebooks = notebooks,
                    selected = filter,
                    onSelect = { filter = it },
                    onAddNotebook = { showAddNotebook = true },
                )
                val searchA11y = stringResource(R.string.notes_search_a11y)
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.notes_search)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = VoxCompactListStyle.SCREEN_HORIZONTAL_DP.dp)
                        .padding(top = 8.dp)
                        .semantics { contentDescription = searchA11y },
                )
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = VoxCompactListStyle.SCREEN_HORIZONTAL_DP.dp,
                        end = VoxCompactListStyle.SCREEN_HORIZONTAL_DP.dp,
                        top = 8.dp,
                        bottom = VoxCompactListStyle.LIST_FAB_CLEARANCE_DP.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(
                        VoxCompactListStyle.ROW_SPACING_DP.dp,
                    ),
                ) {
                    if (visible.isEmpty()) {
                        item {
                            Text(
                                text = stringResource(R.string.notes_empty),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.semantics {
                                    contentDescription = context.getString(R.string.notes_empty)
                                },
                            )
                        }
                    } else {
                        items(visible, key = { it.id }) { note ->
                            VoxNoteRow(
                                note = note,
                                onOpen = { onOpenNote(note.id.toString()) },
                                onShare = { shareNoteAsTxt(context, note) },
                                onDelete = { pendingDelete = note },
                            )
                        }
                    }
                }
            }
        }
    }

    pendingDelete?.let { note ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.notes_delete_confirm_title)) },
            text = {
                Text(stringResource(R.string.notes_delete_confirm_body, note.title))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        store.deleteNote(note.id)
                        Toast.makeText(
                            context,
                            context.getString(R.string.notes_announced_deleted, note.title),
                            Toast.LENGTH_SHORT,
                        ).show()
                        pendingDelete = null
                    },
                ) {
                    Text(stringResource(R.string.notes_delete_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.notes_cancel))
                }
            },
        )
    }

    if (showAddNotebook) {
        AlertDialog(
            onDismissRequest = { showAddNotebook = false },
            title = { Text(stringResource(R.string.notes_notebook_add_title)) },
            text = {
                OutlinedTextField(
                    value = newNotebookName,
                    onValueChange = { newNotebookName = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.notes_field_notebook)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            contentDescription = context.getString(R.string.notes_field_notebook)
                        },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val name = newNotebookName.trim()
                        if (name.isNotEmpty()) {
                            store.createNotebook(name)
                            Toast.makeText(
                                context,
                                context.getString(R.string.notes_announced_notebook_created, name),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                        newNotebookName = ""
                        showAddNotebook = false
                    },
                ) {
                    Text(stringResource(R.string.notes_save))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        newNotebookName = ""
                        showAddNotebook = false
                    },
                ) {
                    Text(stringResource(R.string.notes_cancel))
                }
            },
        )
    }
}

@Composable
private fun NotebookChipsRow(
    notebooks: List<NoteNotebook>,
    selected: NotebookFilter,
    onSelect: (NotebookFilter) -> Unit,
    onAddNotebook: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = VoxCompactListStyle.SCREEN_HORIZONTAL_DP.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val allA11y = stringResource(R.string.notes_filter_all_a11y)
        FilterChip(
            selected = selected is NotebookFilter.All,
            onClick = { onSelect(NotebookFilter.All) },
            label = { Text(stringResource(R.string.notes_filter_all)) },
            modifier = Modifier.semantics { contentDescription = allA11y },
        )
        notebooks.forEach { notebook ->
            FilterChip(
                selected = (selected as? NotebookFilter.Notebook)?.notebook?.id == notebook.id,
                onClick = { onSelect(NotebookFilter.Notebook(notebook)) },
                label = { Text(notebook.name) },
                modifier = Modifier.semantics { contentDescription = notebook.name },
            )
        }
        val addA11y = stringResource(R.string.notes_notebook_add_a11y)
        FilterChip(
            selected = false,
            onClick = onAddNotebook,
            label = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(imageVector = Icons.Rounded.Add, contentDescription = null)
                    Text(stringResource(R.string.notes_notebook_add_chip))
                }
            },
            modifier = Modifier.semantics { contentDescription = addA11y },
        )
    }
}

internal fun shareNoteAsTxt(context: android.content.Context, note: VoxNote) {
    try {
        val file = NoteTxtExporter.writeTxt(context.cacheDir, note)
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, NoteTxtExporter.formatPlainText(note))
            putExtra(Intent.EXTRA_SUBJECT, note.title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(
            Intent.createChooser(intent, context.getString(R.string.notes_share)),
        )
    } catch (e: Exception) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, NoteTxtExporter.formatPlainText(note))
            putExtra(Intent.EXTRA_SUBJECT, note.title)
        }
        context.startActivity(
            Intent.createChooser(intent, context.getString(R.string.notes_share)),
        )
    }
}
