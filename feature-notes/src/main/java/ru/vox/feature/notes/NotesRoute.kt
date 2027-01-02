package ru.vox.feature.notes

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.vox.core.data.notes.NoteAutosave
import ru.vox.core.data.notes.VoxNotesStore

@Composable
fun NotesRoute(
    store: VoxNotesStore,
    autosave: NoteAutosave,
    announce: (Notice, String) -> Unit,
    content: @Composable (NotesUiState, (NotesAction) -> Unit) -> Unit,
) {
    val application = LocalContext.current.applicationContext
    val model = viewModel<NotesViewModel> {
        val preferences by lazy { NotesLastOpenedStore(application) }
        NotesViewModel(
            store,
            autosave,
            createSavedStateHandle(),
            lastOpened = { withContext(Dispatchers.IO) { preferences.getLastOpenedNoteId() } },
            rememberId = { preferences.setLastOpenedNoteId(it) },
        )
    }
    val state by model.state.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val notify by rememberUpdatedState(announce)
    LaunchedEffect(model, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            model.notices.collect { (notice, name) -> notify(notice, name) }
        }
    }
    content(state, model::dispatch)
}
