package ru.vox.assistant.ui.tasks

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ru.vox.assistant.VoxApp

@Composable
internal fun tasksRoute(onBack: () -> Unit = {}): TasksViewModel {
    val context = LocalContext.current
    val app = context.applicationContext as VoxApp
    val owner = viewModel<TasksViewModel> { TasksViewModel(app.voxTasksStore) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val exit by rememberUpdatedState(onBack)
    LaunchedEffect(owner, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            owner.notices.collect { event ->
                event.message?.let {
                    val text = context.getString(it, event.title)
                    Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
                }
                if (event.exit) exit()
            }
        }
    }
    return owner
}
