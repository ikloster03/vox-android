package ru.vox.assistant.ui.plan

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ru.vox.assistant.data.PlanConsentSnapshot
import ru.vox.assistant.data.PlanLoadHealth
import ru.vox.assistant.data.PlanMutationResult
import ru.vox.assistant.data.PlanTask
import ru.vox.assistant.data.PlanTaskStatus
import ru.vox.core.agent.ActionRunSnapshot
import ru.vox.core.agent.ActionRunState

class PlanPresentationTest {
    private val task = PlanTask("id", "task", "original")
    private val done = task.copy(id = "done", status = PlanTaskStatus.COMPLETED)
    private val rows = MutableStateFlow(listOf(task, done))
    private var starts = 0
    private var stops = 0
    private val owner = object : PlanExecutionOwner {
        override val snapshot = MutableStateFlow(ActionRunSnapshot())

        override fun resume(task: PlanTask) {
            starts++
            snapshot.value = ActionRunSnapshot(planTaskId = task.id, state = ActionRunState.RUNNING)
            rows.value = listOf(task.copy(status = PlanTaskStatus.IN_PROGRESS), done)
        }

        override fun pause(id: String) {
            snapshot.value = ActionRunSnapshot()
            rows.value =
                listOf(
                    task.copy(status = PlanTaskStatus.PAUSED, lastCompletedStep = "opened"),
                    done,
                )
        }

        override suspend fun delete(consent: PlanConsentSnapshot): PlanMutationResult<Unit> {
            if (snapshot.value.planTaskId == consent.id) {
                stops++
                snapshot.value = ActionRunSnapshot()
            }
            rows.value = rows.value.filterNot { it.id == consent.id }
            return PlanMutationResult.Ok(Unit)
        }
    }

    private fun screen() = PlanUiState(rows.value, PlanLoadHealth.Ok, owner.snapshot.value)

    @Test
    fun recreatedRoutesReadVoicePauseWithoutReplayingResume() {
        val commands = PlanCommands(rows, owner)
        commands.resume(task.id)
        PlanCommands(rows, owner).resume(task.id)
        commands.pause(done.id)
        assertEquals(task.id, screen().liveId)
        owner.pause(task.id)
        val editor = screen().task(task.id)
        assertEquals(PlanTaskStatus.PAUSED, editor?.status)
        assertEquals("opened", editor?.lastCompletedStep)
        assertEquals(editor, screen().open.single())
        assertEquals(listOf(done), screen().completed)
        assertEquals(1, starts)
    }

    @Test
    fun staleConsentRejectedAndActiveDeletionStopsOnce() = runBlocking {
        val commands = PlanCommands(rows, owner)
        commands.resume(task.id)
        val consent = PlanConsentSnapshot.of(task)
        val renamed = rows.value.first().copy(title = "renamed")
        rows.value = listOf(renamed, done)
        assertEquals(PlanMutationResult.Stale, commands.delete(consent))
        assertEquals(0, stops)
        val fresh = PlanConsentSnapshot.of(renamed)
        assertEquals(PlanMutationResult.Ok(Unit), commands.delete(fresh))
        assertEquals(PlanMutationResult.NotFound, commands.delete(fresh))
        assertEquals(1, stops)
        assertNull(screen().liveId)
        assertEquals(0, screen().open.size)
        assertEquals(1, screen().completed.size)
    }
}
