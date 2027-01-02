package ru.vox.assistant.ui.plan

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import ru.vox.assistant.VoxApp
import ru.vox.assistant.data.PlanConsentSnapshot
import ru.vox.assistant.data.PlanLoadHealth
import ru.vox.assistant.data.PlanMutationResult
import ru.vox.assistant.data.PlanRepository
import ru.vox.assistant.data.PlanTask
import ru.vox.core.agent.ActionRunSnapshot

internal data class PlanUiState(
    val tasks: List<PlanTask>,
    val health: PlanLoadHealth,
    val run: ActionRunSnapshot,
) {
    val open = PlanListFormatting.openTasks(tasks)
    val completed = PlanListFormatting.completedTasks(tasks)
    val liveId = PlanRunActions.liveRunningTaskId(run)

    fun task(id: String?) = tasks.firstOrNull { it.id == id }
}

internal interface PlanExecutionOwner {
    val snapshot: StateFlow<ActionRunSnapshot>

    fun resume(task: PlanTask)

    fun pause(id: String)

    suspend fun delete(consent: PlanConsentSnapshot): PlanMutationResult<Unit>
}

internal class PlanCommands(
    private val tasks: StateFlow<List<PlanTask>>,
    private val owner: PlanExecutionOwner,
) {
    fun resume(id: String) {
        val task = tasks.value.firstOrNull { it.id == id } ?: return
        if (PlanRunActions.canResume(
                task,
                PlanRunActions.liveRunningTaskId(owner.snapshot.value),
            )
        ) {
            owner.resume(task)
        }
    }

    fun pause(id: String) {
        if (PlanRunActions.liveRunningTaskId(owner.snapshot.value) == id) owner.pause(id)
    }

    suspend fun delete(consent: PlanConsentSnapshot): PlanMutationResult<Unit> {
        val task =
            tasks.value.firstOrNull { it.id == consent.id } ?: return PlanMutationResult.NotFound
        if (!consent.matches(task)) return PlanMutationResult.Stale
        // The repository repeats the identity check under its write lock.
        return owner.delete(consent)
    }
}

internal class PlanViewModel(private val repository: PlanRepository, owner: PlanExecutionOwner) :
    ViewModel() {
    val commands = PlanCommands(repository.tasks, owner)
    val state = combine(repository.tasks, repository.loadHealth, owner.snapshot, ::PlanUiState)
        .stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            PlanUiState(repository.tasks.value, repository.loadHealth.value, owner.snapshot.value),
        )

    suspend fun retryLoadAsync() = repository.retryLoadAsync()

    suspend fun addAsync(title: String, details: String, scheduledNote: String?) =
        repository.addAsync(title = title, details = details, scheduledNote = scheduledNote)

    suspend fun editAsync(id: String, title: String, details: String, scheduledNote: String?) =
        repository.editAsync(
            id = id,
            title = title,
            details = details,
            scheduledNote = scheduledNote,
        )
}

private class AppPlanExecutionOwner(private val app: VoxApp) : PlanExecutionOwner {
    private val coordinator = app.actionTransparency
    override val snapshot = coordinator.tracker.snapshot

    override fun resume(task: PlanTask) {
        val resume = coordinator.prepareUiResume(task)
        app.agentSession.submit(resume.agentText, planTaskId = resume.planTaskId)
    }

    override fun pause(id: String) {
        coordinator.pausePlanTask(id)
    }

    // Navigation must not cancel cleanup between the durable deletion and overlay dismissal.
    override suspend fun delete(consent: PlanConsentSnapshot) = app.applicationScope.async {
        coordinator.deletePlanTaskFromUiAsync(consent.id, consent)
    }.await()
}

@Composable
internal fun planViewModel(): PlanViewModel {
    val app = LocalContext.current.applicationContext as VoxApp
    return viewModel { PlanViewModel(app.planRepository, AppPlanExecutionOwner(app)) }
}
