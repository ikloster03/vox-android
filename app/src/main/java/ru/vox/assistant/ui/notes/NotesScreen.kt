package ru.vox.assistant.ui.notes

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import ru.vox.assistant.R
import ru.vox.assistant.VoxApp
import ru.vox.assistant.ui.components.VoxCompactListStyle
import ru.vox.core.data.notes.NoteFragmentHelper
import ru.vox.core.data.notes.NoteNotebook
import ru.vox.core.data.notes.NotePatch
import ru.vox.core.data.notes.OptionalBool
import ru.vox.core.data.notes.OptionalNoteString
import ru.vox.core.data.notes.VoxNote
import ru.vox.core.data.storage.RevisionOrderedWriter
import ru.vox.core.data.storage.StorageLoadState

@OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    ExperimentalLayoutApi::class,
)
@Composable
fun NotesScreen() {
    val context = LocalContext.current
    val app = context.applicationContext as VoxApp
    val store = remember { app.voxNotesStore }
    val lastOpenedStore = remember { NotesLastOpenedStore(context) }
    val allNotes by store.notes.collectAsState()
    val notebooks by store.notebooks.collectAsState()
    val loadState by store.loadState.collectAsState()
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val imeVisible = WindowInsets.isImeVisible

    var notebookFilter by remember { mutableStateOf<NotesNotebookFilter>(NotesNotebookFilter.All) }
    var drawerSort by remember { mutableStateOf(NotesDrawerSort.UpdatedNewest) }
    var drawerQuery by remember { mutableStateOf("") }
    var showNotebooksSheet by remember { mutableStateOf(false) }
    var showAddNotebook by remember { mutableStateOf(false) }
    var newNotebookName by remember { mutableStateOf("") }
    var renameNotebook by remember { mutableStateOf<NoteNotebook?>(null) }
    var renameValue by remember { mutableStateOf("") }
    var pendingDeleteNote by remember { mutableStateOf<VoxNote?>(null) }
    var pendingDeleteNotebook by remember { mutableStateOf<NoteNotebook?>(null) }
    var overflowOpen by remember { mutableStateOf(false) }
    var cursorParagraph by remember { mutableIntStateOf(1) }

    val untitled = stringResource(R.string.notes_untitled)
    val allNotesLabel = stringResource(R.string.notes_notebooks_all_label)
    val loadingLabel = stringResource(R.string.storage_loading)
    val loadErrorLabel = stringResource(R.string.storage_load_error)
    val retryLabel = stringResource(R.string.storage_retry)

    val filteredForEditor = remember(allNotes, notebookFilter) {
        NotesPureWriterSelection.filterNotes(allNotes, notebookFilter)
    }
    var activeNoteId by remember {
        mutableStateOf(lastOpenedStore.getLastOpenedNoteId())
    }

    LaunchedEffect(filteredForEditor, notebookFilter) {
        val resolved = NotesPureWriterSelection.resolveActiveNoteId(
            filteredForEditor,
            activeNoteId,
        )
        if (resolved != activeNoteId) {
            activeNoteId = resolved
        }
    }

    val activeNote = activeNoteId?.let { id -> allNotes.firstOrNull { it.id == id } }
    var titleValue by remember { mutableStateOf(TextFieldValue("")) }
    var bodyValue by remember { mutableStateOf(TextFieldValue("")) }
    var preserveOriginal by remember { mutableStateOf(false) }
    var loadedNoteId by remember { mutableLongStateOf(-1L) }
    var dirty by remember { mutableStateOf(false) }
    var pendingDirtyRevision by remember { mutableLongStateOf(0L) }

    data class NoteDraft(
        val id: Long,
        val title: String,
        val content: String,
        val preserveOriginal: Boolean,
    )

    val autosave = remember {
        RevisionOrderedWriter(
            scope = scope,
            dispatchers = app.storageDispatchers,
            debounceMs = 450L,
            commit = { draft: NoteDraft ->
                store.updateNote(
                    draft.id,
                    NotePatch(
                        title = draft.title,
                        content = OptionalNoteString(draft.content),
                        preserveOriginalText = OptionalBool(draft.preserveOriginal),
                    ),
                )
            },
        )
    }

    LaunchedEffect(activeNote?.id) {
        val note = activeNote
        if (note == null) {
            if (loadedNoteId != -2L) {
                titleValue = TextFieldValue("")
                bodyValue = TextFieldValue("")
                preserveOriginal = false
                loadedNoteId = -2L
                dirty = false
                pendingDirtyRevision = 0L
                cursorParagraph = 1
            }
            return@LaunchedEffect
        }
        if (note.id == loadedNoteId) return@LaunchedEffect
        if (dirty) {
            // Local typing already created/switched this id — keep the in-progress text.
            loadedNoteId = note.id
            lastOpenedStore.setLastOpenedNoteId(note.id)
            return@LaunchedEffect
        }
        titleValue = TextFieldValue(
            if (note.title == untitled) "" else note.title,
        )
        bodyValue = TextFieldValue(note.content)
        preserveOriginal = note.preserveOriginalText
        loadedNoteId = note.id
        cursorParagraph = 1
        lastOpenedStore.setLastOpenedNoteId(note.id)
    }

    fun queuePersist(force: Boolean = false) {
        val id = activeNoteId ?: return
        if (!dirty && !force) return
        val title = titleValue.text.trim().ifEmpty { untitled }
        val draft = NoteDraft(
            id = id,
            title = title,
            content = bodyValue.text,
            preserveOriginal = preserveOriginal,
        )
        if (force) {
            autosave.submitNow(draft) { rev ->
                scope.launch {
                    if (rev == pendingDirtyRevision || rev == autosave.currentRevision) {
                        dirty = false
                    }
                }
            }
        } else {
            val rev = autosave.submit(
                payload = draft,
                onAccepted = { pendingDirtyRevision = it },
                onCommitted = { committed ->
                    scope.launch {
                        if (committed == pendingDirtyRevision) {
                            dirty = false
                        }
                    }
                },
            )
            pendingDirtyRevision = rev
        }
    }

    fun createBlankNote(announce: Boolean = true) {
        queuePersist(force = true)
        scope.launch {
            val notebookId = (notebookFilter as? NotesNotebookFilter.Notebook)?.id
            val note = store.createNote(
                title = untitled,
                content = "",
                notebookId = notebookId,
                preserveOriginalText = false,
            )
            titleValue = TextFieldValue("")
            bodyValue = TextFieldValue("")
            preserveOriginal = false
            cursorParagraph = 1
            dirty = false
            pendingDirtyRevision = 0L
            loadedNoteId = note.id
            activeNoteId = note.id
            lastOpenedStore.setLastOpenedNoteId(note.id)
            if (announce) {
                Toast.makeText(
                    context,
                    context.getString(R.string.notes_announced_created, note.title),
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    fun ensureNoteForTyping() {
        if (activeNoteId != null) return
        createBlankNote(announce = false)
        dirty = true
    }

    val drawerNotes = remember(allNotes, notebookFilter, drawerQuery, drawerSort) {
        NotesPureWriterSelection.drawerNotes(
            notes = allNotes,
            filter = notebookFilter,
            query = drawerQuery,
            sort = drawerSort,
        )
    }
    val notebookPillLabel = NotesPureWriterSelection.notebookLabel(
        filter = notebookFilter,
        notebooks = notebooks,
        allLabel = allNotesLabel,
    )
    val totalWords = PureWriterWordCounter.countWords(bodyValue.text)
    val currentWord = PureWriterWordCounter.wordIndexAtCursor(
        bodyValue.text,
        bodyValue.selection.start,
    )
    val paragraphs = remember(bodyValue.text) { NoteFragmentHelper.paragraphs(bodyValue.text) }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = true,
        drawerContent = {
            NotesDrawerPanel(
                notes = drawerNotes,
                activeNoteId = activeNoteId,
                notebookSubtitle = notebookPillLabel,
                sort = drawerSort,
                query = drawerQuery,
                onQueryChange = { drawerQuery = it },
                onToggleSort = {
                    drawerSort = when (drawerSort) {
                        NotesDrawerSort.UpdatedNewest -> NotesDrawerSort.TitleAsc
                        NotesDrawerSort.TitleAsc -> NotesDrawerSort.UpdatedNewest
                    }
                },
                onOpenNote = { note ->
                    queuePersist(force = true)
                    activeNoteId = note.id
                    lastOpenedStore.setLastOpenedNoteId(note.id)
                    dirty = false
                    pendingDirtyRevision = 0L
                    scope.launch { drawerState.close() }
                },
                onDeleteNote = { pendingDeleteNote = it },
            )
        },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .imePadding(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp)
                    .padding(top = 12.dp)
                    .padding(
                        bottom = if (imeVisible) {
                            12.dp
                        } else {
                            (
                                VoxCompactListStyle.FAB_SIZE_DP +
                                    VoxCompactListStyle.FAB_ABOVE_PILL_GAP_DP + 8
                                ).dp
                        },
                    ),
            ) {
                when (val state = loadState) {
                    StorageLoadState.Loading -> {
                        Text(
                            text = loadingLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.semantics {
                                contentDescription = loadingLabel
                                liveRegion = LiveRegionMode.Polite
                            },
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        CircularProgressIndicator(
                            modifier = Modifier
                                .size(28.dp)
                                .semantics { contentDescription = loadingLabel },
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    is StorageLoadState.Failed -> {
                        Text(
                            text = loadErrorLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.semantics {
                                contentDescription = loadErrorLabel
                                liveRegion = LiveRegionMode.Assertive
                            },
                        )
                        TextButton(
                            onClick = { scope.launch { store.load() } },
                            modifier = Modifier.semantics {
                                contentDescription = retryLabel
                            },
                        ) {
                            Text(retryLabel)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        // Keep prior notes visible when a reload fails.
                        if (state.recoverable && allNotes.isEmpty()) {
                            // nothing else to show yet
                        }
                    }
                    StorageLoadState.Ready -> Unit
                }

                NotesTopBar(
                    titleValue = titleValue,
                    onTitleChange = { value ->
                        ensureNoteForTyping()
                        titleValue = value
                        dirty = true
                        queuePersist()
                    },
                    onOpenDrawer = { scope.launch { drawerState.open() } },
                    onShare = {
                        val note = activeNote ?: return@NotesTopBar
                        queuePersist(force = true)
                        scope.launch {
                            val fresh = store.getNote(note.id) ?: note
                            shareNoteAsTxt(context, fresh)
                        }
                    },
                    overflowOpen = overflowOpen,
                    onOverflowOpenChange = { overflowOpen = it },
                    preserveOriginal = preserveOriginal,
                    onTogglePreserve = {
                        ensureNoteForTyping()
                        preserveOriginal = !preserveOriginal
                        dirty = true
                        queuePersist()
                    },
                    onPrevParagraph = {
                        cursorParagraph = NoteFragmentHelper.prevIndex(
                            bodyValue.text,
                            cursorParagraph,
                        )
                    },
                    onNextParagraph = {
                        cursorParagraph = NoteFragmentHelper.nextIndex(
                            bodyValue.text,
                            cursorParagraph,
                        )
                    },
                    fragmentStatus = stringResource(
                        R.string.notes_fragment_status,
                        cursorParagraph,
                        paragraphs.size.coerceAtLeast(0),
                    ),
                    canShareOrDelete = activeNote != null,
                    onDelete = { pendingDeleteNote = activeNote },
                    wordCurrent = currentWord,
                    wordTotal = totalWords,
                )

                Spacer(modifier = Modifier.height(8.dp))

                val bodyA11y = stringResource(R.string.notes_field_content)
                val bodyPlaceholder = stringResource(R.string.notes_body_placeholder)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                ) {
                    BasicTextField(
                        value = bodyValue,
                        onValueChange = { value ->
                            ensureNoteForTyping()
                            bodyValue = value
                            dirty = true
                            queuePersist()
                        },
                        textStyle = TextStyle(
                            color = MaterialTheme.colorScheme.onBackground,
                            fontSize = 17.sp,
                            lineHeight = 28.sp,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { contentDescription = bodyA11y },
                        decorationBox = { inner ->
                            Box(modifier = Modifier.fillMaxWidth()) {
                                if (bodyValue.text.isEmpty()) {
                                    Text(
                                        text = bodyPlaceholder,
                                        style = TextStyle(
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                .copy(alpha = 0.55f),
                                            fontSize = 17.sp,
                                            lineHeight = 28.sp,
                                        ),
                                    )
                                }
                                inner()
                            }
                        },
                    )
                }
            }

            if (!imeVisible) {
                NotesBottomChrome(
                    notebookLabel = notebookPillLabel,
                    onOpenNotebooks = { showNotebooksSheet = true },
                    onNewNote = { createBlankNote() },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(
                            start = 16.dp,
                            end = 16.dp,
                            bottom = VoxCompactListStyle.FAB_ABOVE_PILL_GAP_DP.dp,
                        ),
                )
            }
        }
    }

    if (showNotebooksSheet) {
        NotebooksBottomSheet(
            notebooks = notebooks,
            notes = allNotes,
            selected = notebookFilter,
            onSelect = { filter ->
                queuePersist(force = true)
                notebookFilter = filter
            },
            onAddNotebook = {
                showNotebooksSheet = false
                showAddNotebook = true
            },
            onRenameNotebook = { notebook ->
                showNotebooksSheet = false
                renameNotebook = notebook
                renameValue = notebook.name
            },
            onDeleteNotebook = { notebook ->
                showNotebooksSheet = false
                pendingDeleteNotebook = notebook
            },
            onDismiss = { showNotebooksSheet = false },
        )
    }

    pendingDeleteNote?.let { note ->
        AlertDialog(
            onDismissRequest = { pendingDeleteNote = null },
            title = { Text(stringResource(R.string.notes_delete_confirm_title)) },
            text = {
                Text(stringResource(R.string.notes_delete_confirm_body, note.title))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            store.deleteNote(note.id)
                            if (activeNoteId == note.id) {
                                activeNoteId = null
                                lastOpenedStore.setLastOpenedNoteId(null)
                                dirty = false
                                pendingDirtyRevision = 0L
                            }
                            Toast.makeText(
                                context,
                                context.getString(R.string.notes_announced_deleted, note.title),
                                Toast.LENGTH_SHORT,
                            ).show()
                            pendingDeleteNote = null
                        }
                    },
                ) {
                    Text(stringResource(R.string.notes_delete_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteNote = null }) {
                    Text(stringResource(R.string.notes_cancel))
                }
            },
        )
    }

    pendingDeleteNotebook?.let { notebook ->
        AlertDialog(
            onDismissRequest = { pendingDeleteNotebook = null },
            title = { Text(stringResource(R.string.notes_notebook_delete_confirm_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.notes_notebook_delete_confirm_body,
                        notebook.name,
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            store.deleteNotebook(notebook.id)
                            if ((notebookFilter as? NotesNotebookFilter.Notebook)?.id ==
                                notebook.id
                            ) {
                                notebookFilter = NotesNotebookFilter.All
                            }
                            Toast.makeText(
                                context,
                                context.getString(
                                    R.string.notes_announced_notebook_deleted,
                                    notebook.name,
                                ),
                                Toast.LENGTH_SHORT,
                            ).show()
                            pendingDeleteNotebook = null
                        }
                    },
                ) {
                    Text(stringResource(R.string.notes_delete_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteNotebook = null }) {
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
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val name = newNotebookName.trim()
                        if (name.isNotEmpty()) {
                            scope.launch {
                                store.createNotebook(name)
                                Toast.makeText(
                                    context,
                                    context.getString(
                                        R.string.notes_announced_notebook_created,
                                        name,
                                    ),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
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

    renameNotebook?.let { notebook ->
        AlertDialog(
            onDismissRequest = { renameNotebook = null },
            title = { Text(stringResource(R.string.notes_notebook_rename_title)) },
            text = {
                OutlinedTextField(
                    value = renameValue,
                    onValueChange = { renameValue = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.notes_field_notebook)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val name = renameValue.trim()
                        if (name.isNotEmpty()) {
                            scope.launch {
                                store.renameNotebook(notebook.id, name)
                                Toast.makeText(
                                    context,
                                    context.getString(
                                        R.string.notes_announced_notebook_renamed,
                                        name,
                                    ),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        }
                        renameNotebook = null
                    },
                ) {
                    Text(stringResource(R.string.notes_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { renameNotebook = null }) {
                    Text(stringResource(R.string.notes_cancel))
                }
            },
        )
    }
}

@Composable
private fun NotesTopBar(
    titleValue: TextFieldValue,
    onTitleChange: (TextFieldValue) -> Unit,
    onOpenDrawer: () -> Unit,
    onShare: () -> Unit,
    overflowOpen: Boolean,
    onOverflowOpenChange: (Boolean) -> Unit,
    preserveOriginal: Boolean,
    onTogglePreserve: () -> Unit,
    onPrevParagraph: () -> Unit,
    onNextParagraph: () -> Unit,
    fragmentStatus: String,
    canShareOrDelete: Boolean,
    onDelete: () -> Unit,
    wordCurrent: Int,
    wordTotal: Int,
) {
    val context = LocalContext.current
    val drawerA11y = stringResource(R.string.notes_open_drawer_a11y)
    val titlePlaceholder = stringResource(R.string.notes_title_placeholder)
    val overflowA11y = stringResource(R.string.notes_overflow_a11y)
    val shareA11y = stringResource(R.string.notes_share)
    val preserveA11y = stringResource(R.string.notes_preserve_a11y)
    val preserveState = if (preserveOriginal) {
        stringResource(R.string.notes_preserve_on)
    } else {
        stringResource(R.string.notes_preserve_off)
    }
    val counterA11y = if (wordTotal == 0) {
        stringResource(R.string.notes_word_counter_total_a11y, 0)
    } else {
        stringResource(R.string.notes_word_counter_a11y, wordCurrent, wordTotal)
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onOpenDrawer)
                    .semantics {
                        role = Role.Button
                        contentDescription = drawerA11y
                    },
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Icon(
                        imageVector = Icons.Rounded.Menu,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            BasicTextField(
                value = titleValue,
                onValueChange = onTitleChange,
                singleLine = true,
                textStyle = TextStyle(
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp)
                    .semantics {
                        contentDescription = context.getString(R.string.notes_field_title)
                    },
                decorationBox = { inner ->
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (titleValue.text.isEmpty()) {
                            Text(
                                text = titlePlaceholder,
                                style = TextStyle(
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                        .copy(alpha = 0.55f),
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = TextAlign.Center,
                            )
                        }
                        inner()
                    }
                },
            )
            Surface(
                shape = RoundedCornerShape(percent = 50),
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 2.dp),
                ) {
                    IconButton(
                        onClick = onShare,
                        enabled = canShareOrDelete,
                        modifier = Modifier.semantics {
                            contentDescription = shareA11y
                            role = Role.Button
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Box {
                        IconButton(
                            onClick = { onOverflowOpenChange(true) },
                            modifier = Modifier.semantics {
                                contentDescription = overflowA11y
                                role = Role.Button
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        DropdownMenu(
                            expanded = overflowOpen,
                            onDismissRequest = { onOverflowOpenChange(false) },
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.notes_share)) },
                                enabled = canShareOrDelete,
                                onClick = {
                                    onOverflowOpenChange(false)
                                    onShare()
                                },
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        stringResource(R.string.notes_field_preserve) +
                                            if (preserveOriginal) " ✓" else "",
                                    )
                                },
                                onClick = {
                                    onOverflowOpenChange(false)
                                    onTogglePreserve()
                                },
                                modifier = Modifier.semantics {
                                    contentDescription = preserveA11y
                                    stateDescription = preserveState
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(fragmentStatus) },
                                onClick = { onOverflowOpenChange(false) },
                                enabled = false,
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.notes_fragment_prev)) },
                                onClick = {
                                    onOverflowOpenChange(false)
                                    onPrevParagraph()
                                },
                                modifier = Modifier.semantics {
                                    contentDescription = context.getString(
                                        R.string.notes_fragment_prev_a11y,
                                    )
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.notes_fragment_next)) },
                                onClick = {
                                    onOverflowOpenChange(false)
                                    onNextParagraph()
                                },
                                modifier = Modifier.semantics {
                                    contentDescription = context.getString(
                                        R.string.notes_fragment_next_a11y,
                                    )
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.notes_delete)) },
                                enabled = canShareOrDelete,
                                onClick = {
                                    onOverflowOpenChange(false)
                                    onDelete()
                                },
                            )
                        }
                    }
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
            horizontalArrangement = Arrangement.End,
        ) {
            Surface(
                shape = RoundedCornerShape(percent = 50),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
                modifier = Modifier.semantics {
                    contentDescription = counterA11y
                },
            ) {
                Text(
                    text = PureWriterWordCounter.formatCounter(wordCurrent, wordTotal),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun NotesBottomChrome(
    notebookLabel: String,
    onOpenNotebooks: () -> Unit,
    onNewNote: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val notebookA11y = stringResource(R.string.notes_notebook_pill_a11y, notebookLabel)
    val newA11y = stringResource(R.string.notes_new_note_a11y)
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Surface(
            shape = RoundedCornerShape(percent = 50),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .defaultMinSize(minHeight = VoxCompactListStyle.MIN_TOUCH_DP.dp)
                .clip(RoundedCornerShape(percent = 50))
                .clickable(onClick = onOpenNotebooks)
                .semantics {
                    role = Role.Button
                    contentDescription = notebookA11y
                },
        ) {
            Text(
                text = notebookLabel,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                maxLines = 1,
            )
        }
        FloatingActionButton(
            onClick = onNewNote,
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            shape = CircleShape,
            modifier = Modifier
                .size(56.dp)
                .semantics {
                    contentDescription = newA11y
                    role = Role.Button
                },
        ) {
            Icon(imageVector = Icons.Rounded.Add, contentDescription = null)
        }
    }
}
