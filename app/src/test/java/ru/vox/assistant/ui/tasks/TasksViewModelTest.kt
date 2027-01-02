package ru.vox.assistant.ui.tasks

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import ru.vox.assistant.ui.components.VoxQuickAddLogic.TaskQuickAddDraft
import ru.vox.core.data.tasks.InMemoryVoxTasksStore
import ru.vox.core.data.tasks.TaskDateTimeParser
import ru.vox.core.data.tasks.TaskPatch
import ru.vox.core.data.tasks.VoxTask
import ru.vox.core.data.tasks.VoxTasksStore

@OptIn(ExperimentalCoroutinesApi::class)
class TasksViewModelTest {
    private val store = InMemoryVoxTasksStore()
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setup() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun teardown() {
        Dispatchers.resetMain()
    }

    @Test
    fun rotationDuringQuickAddPreservesPayloadAndSingleWrite() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        val delayed = object : VoxTasksStore by store {
            override suspend fun createTask(
                title: String,
                description: String?,
                projectId: Long?,
                startTimeMs: Long?,
                endTimeMs: Long?,
                deadlineMs: Long?,
            ): VoxTask {
                gate.await()
                return store.createTask(
                    title,
                    description,
                    projectId,
                    startTimeMs,
                    endTimeMs,
                    deadlineMs,
                )
            }
        }
        val model = TasksViewModel(delayed)
        val project = store.createProject("Работа")
        val first = backgroundScope.launch { model.state.collect() }
        val quick = TaskQuickAddDraft(
            title = "Call",
            projectId = project.id,
            deadlineText = "2030-07-01T10:20:00Z",
        )
        model.dispatch(TasksAction.Quick(quick))
        model.dispatch(TasksAction.Submit)
        runCurrent()
        first.cancel()
        runCurrent()
        backgroundScope.launch { model.state.collect() }
        model.dispatch(TasksAction.Submit)
        runCurrent()
        assertEquals(quick, model.state.value.selection.quick)
        gate.complete(Unit)
        runCurrent()
        val task = store.tasks.value.single()
        assertEquals(project.id, task.projectId)
        assertEquals(TaskDateTimeParser.parse(quick.deadlineText), task.deadlineMs)
        assertNull(model.state.value.selection.quick)
    }

    @Test
    fun resumeShowsVoiceEditWithoutReplayingDeleteOrResettingFilter() = runTest(dispatcher) {
        val model = TasksViewModel(store)
        val project = store.createProject("Work")
        val view = TasksViewFilter.Project(project)
        val task = store.createTask("Call", projectId = project.id)
        val old = store.createTask("Old", projectId = project.id)
        val first = backgroundScope.launch { model.state.collect() }
        model.dispatch(TasksAction.Filter(view))
        model.dispatch(TasksAction.Delete(old))
        runCurrent()
        first.cancel()
        runCurrent()
        store.updateTask(task.id, TaskPatch(title = "Позвонить"))
        backgroundScope.launch { model.state.collect() }
        runCurrent()
        assertEquals(view, model.state.value.selection.view)
        assertEquals("Позвонить", model.state.value.visible.single().title)
        assertNull(store.getTask(old.id))
    }

    @Test
    fun projectNeedsMatchingConfirmationAndLeavesTaskInInbox() = runTest(dispatcher) {
        val model = TasksViewModel(store)
        val project = store.createProject("Work")
        val task = store.createTask("Task", projectId = project.id)
        model.dispatch(TasksAction.RequestRemoval(project))
        model.dispatch(TasksAction.RemoveProject(project.copy(name = "Other")))
        runCurrent()
        assertEquals(project, store.getProject(project.id))
        model.dispatch(TasksAction.RemoveProject(project))
        runCurrent()
        assertNull(store.getProject(project.id))
        assertNull(checkNotNull(store.getTask(task.id)).projectId)
    }
}
