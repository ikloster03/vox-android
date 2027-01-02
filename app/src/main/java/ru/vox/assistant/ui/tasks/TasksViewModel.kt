package ru.vox.assistant.ui.tasks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ru.vox.assistant.R
import ru.vox.assistant.ui.components.VoxQuickAddLogic
import ru.vox.assistant.ui.components.VoxQuickAddLogic.TaskQuickAddDraft
import ru.vox.core.data.storage.StorageLoadState
import ru.vox.core.data.tasks.TaskPatch
import ru.vox.core.data.tasks.TaskProject
import ru.vox.core.data.tasks.VoxTask
import ru.vox.core.data.tasks.VoxTasksStore

internal data class TasksSelection(
    val view: TasksViewFilter = TasksViewFilter.Inbox,
    val showCompleted: Boolean = false,
    val quick: TaskQuickAddDraft? = null,
    val detailId: Long? = null,
    val detail: VoxTaskDetailLogic.Draft? = null,
    val projectName: String? = null,
    val removal: TaskProject? = null,
    val saving: Boolean = false,
)

internal data class TasksUiState(
    val selection: TasksSelection,
    val tasks: List<VoxTask>,
    val projects: List<TaskProject>,
    val loadState: StorageLoadState,
) {
    val visible = TasksViewFiltering.filterTasks(
        tasks,
        TasksViewFiltering.toListFilter(selection.view, selection.showCompleted),
    )
}

internal sealed interface TasksAction {
    data class Filter(val view: TasksViewFilter) : TasksAction
    data object ToggleCompleted : TasksAction
    data class Quick(val draft: TaskQuickAddDraft?) : TasksAction
    data object Submit : TasksAction
    data class ProjectName(val name: String?) : TasksAction
    data object CreateProject : TasksAction
    data class Complete(val task: VoxTask) : TasksAction
    data class Detail(val id: Long?) : TasksAction
    data class Edit(val id: Long, val draft: VoxTaskDetailLogic.Draft) : TasksAction
    data class Delete(val task: VoxTask, val exit: Boolean = false) : TasksAction
    data class Save(val id: Long?, val patch: TaskPatch) : TasksAction
    data class RequestRemoval(val project: TaskProject?) : TasksAction
    data class RemoveProject(val project: TaskProject) : TasksAction
    data object Retry : TasksAction
}

internal data class TaskNotice(
    val message: Int? = null,
    val title: String = "",
    val exit: Boolean = false,
)

internal class TasksViewModel(private val store: VoxTasksStore) : ViewModel() {
    private val selection = MutableStateFlow(TasksSelection())
    private val messages = Channel<TaskNotice>(Channel.UNLIMITED)
    val notices = messages.receiveAsFlow()
    private val writes = Mutex()
    val state = combine(selection, store.tasks, store.projects, store.loadState, ::TasksUiState)
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(),
            TasksUiState(
                selection.value,
                store.tasks.value,
                store.projects.value,
                store.loadState.value,
            ),
        )

    fun dispatch(action: TasksAction) {
        val current = selection.value
        when (action) {
            is TasksAction.Filter -> selection.value = current.copy(view = action.view)
            TasksAction.ToggleCompleted ->
                selection.value = current.copy(showCompleted = !current.showCompleted)
            is TasksAction.Quick -> if (!current.saving) {
                selection.value = current.copy(quick = action.draft)
            }
            TasksAction.Submit -> submit(current)
            is TasksAction.ProjectName -> selection.value = current.copy(projectName = action.name)
            TasksAction.CreateProject -> createProject(current)
            is TasksAction.Detail -> selection.value = current.copy(
                detailId = action.id,
                detail = null,
            )
            is TasksAction.Edit -> edit(action)
            is TasksAction.Complete -> write {
                val task = store.setCompleted(action.task.id, !action.task.isCompleted)
                if (task != null) announceCompleted(task)
            }
            is TasksAction.Delete -> delete(action)
            is TasksAction.Save -> save(action)
            is TasksAction.RequestRemoval ->
                selection.value = current.copy(removal = action.project)
            is TasksAction.RemoveProject -> removeProject(action.project)
            TasksAction.Retry -> write { store.load() }
        }
    }

    private fun removeProject(project: TaskProject) {
        if (selection.value.removal != project) return
        selection.value = selection.value.copy(removal = null)
        exclusive {
            check(store.getProject(project.id) == project)
            check(store.deleteProject(project.id))
            selection.value = selection.value.copy(view = TasksViewFilter.Inbox)
        }
    }

    private fun submit(current: TasksSelection) {
        val draft = current.quick ?: return
        val payload = VoxQuickAddLogic.buildTaskPayload(draft) ?: return
        exclusive {
            val created = store.createTask(
                payload.title,
                payload.description,
                payload.projectId,
                payload.startTimeMs,
                payload.endTimeMs,
                payload.deadlineMs,
            )
            selection.value = selection.value.copy(quick = null)
            messages.send(TaskNotice(R.string.tasks_announced_created, created.title))
        }
    }

    private fun createProject(current: TasksSelection) {
        val name = current.projectName?.trim()?.takeIf { it.isNotEmpty() } ?: return
        exclusive {
            val project = store.createProject(name)
            val latest = selection.value
            val quick = latest.quick
            selection.value = latest.copy(
                projectName = null,
                quick = quick?.copy(projectId = project.id, projectLabel = project.name),
                view = if (quick == null) TasksViewFilter.Project(project) else latest.view,
            )
            messages.send(TaskNotice(R.string.tasks_announced_project_created, name))
        }
    }

    private fun edit(action: TasksAction.Edit) {
        if (selection.value.detailId != action.id) return
        selection.value = selection.value.copy(detail = action.draft)
        write {
            val task = store.getTask(action.id) ?: return@write
            val patch = VoxTaskDetailLogic.buildPatch(task, action.draft) ?: return@write
            val saved = store.updateTask(task.id, patch)
            if (saved != null && saved.isCompleted != task.isCompleted) announceCompleted(saved)
        }
    }

    private suspend fun announceCompleted(task: VoxTask) {
        val message = if (task.isCompleted) {
            R.string.tasks_announced_completed
        } else {
            R.string.tasks_announced_active
        }
        messages.send(TaskNotice(message, task.title))
    }

    private fun delete(action: TasksAction.Delete) = exclusive(exit = action.exit) {
        check(store.deleteTask(action.task.id))
        selection.value = selection.value.copy(detailId = null, detail = null)
        messages.send(TaskNotice(R.string.tasks_announced_deleted, action.task.title, action.exit))
    }

    private fun save(action: TasksAction.Save) = exclusive(exit = true) {
        val patch = action.patch
        if (action.id == null) {
            val task = store.createTask(
                checkNotNull(patch.title),
                patch.description?.value,
                patch.project?.projectId,
                patch.startTimeMs?.value,
                patch.endTimeMs?.value,
                patch.deadlineMs?.value,
            )
            if (patch.isCompleted == true) store.setCompleted(task.id, true)
            messages.send(TaskNotice(R.string.tasks_announced_created, task.title, exit = true))
        } else {
            checkNotNull(store.updateTask(action.id, patch))
            messages.send(TaskNotice(exit = true))
        }
    }

    // Reserve synchronously before launching so IME and button submissions cannot race.
    private fun exclusive(exit: Boolean = false, block: suspend () -> Unit) {
        if (selection.value.saving) return
        selection.value = selection.value.copy(saving = true)
        write {
            block()
            if (!exit) selection.value = selection.value.copy(saving = false)
        }
    }

    private fun write(block: suspend () -> Unit) {
        viewModelScope.launch {
            writes.withLock {
                try {
                    block()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    ru.vox.core.debug.VoxDebugLog.e(
                        "Tasks",
                        "Task operation failed: ${error.stackTraceToString()}",
                    )
                    selection.value = selection.value.copy(saving = false)
                    messages.send(TaskNotice(R.string.tasks_write_failed))
                }
            }
        }
    }
}
