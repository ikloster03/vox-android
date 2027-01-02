package ru.vox.assistant.ui.assistant

import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ru.vox.assistant.data.PlanRepository
import ru.vox.assistant.data.PlanTaskStatus
import ru.vox.core.agent.AgentTurnOutcome

class ActionTransparencyTurnOutcomeTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var repo: PlanRepository
    private lateinit var coord: ActionTransparencyCoordinator

    @Before
    fun setUp() {
        val file = File(tmp.root, PlanRepository.FILE_NAME)
        repo = PlanRepository(file)
        coord = ActionTransparencyCoordinator(
            planRepository = repo,
            speakStep = {},
            cancelAgent = {},
        )
    }

    @Test
    fun completed_marksPlanCompleted() = runBlocking {
        coord.beginUserTask("Сделай дело")
        coord.onAgentTurnFinished(AgentTurnOutcome.Completed)
        coord.awaitDurablePlanWritesForTest()
        assertEquals(PlanTaskStatus.COMPLETED, repo.list().single().status)
    }

    @Test
    fun rejected_doesNotMarkCompleted() = runBlocking {
        coord.beginUserTask("Удали факт")
        coord.onAgentTurnFinished(AgentTurnOutcome.Rejected)
        coord.awaitDurablePlanWritesForTest()
        assertTrue(repo.list().none { it.status == PlanTaskStatus.COMPLETED })
        assertTrue(repo.list().any { it.status == PlanTaskStatus.PAUSED })
    }

    @Test
    fun failed_doesNotMarkCompleted() = runBlocking {
        coord.beginUserTask("Отправь сообщение")
        coord.onAgentTurnFinished(AgentTurnOutcome.Failed)
        coord.awaitDurablePlanWritesForTest()
        assertTrue(repo.list().none { it.status == PlanTaskStatus.COMPLETED })
        assertTrue(repo.list().any { it.status == PlanTaskStatus.PAUSED })
    }

    @Test
    fun needsInput_leavesInProgress() = runBlocking {
        coord.beginUserTask("Удали факт")
        val before = repo.list().single()
        assertEquals(PlanTaskStatus.IN_PROGRESS, before.status)
        coord.onAgentTurnFinished(AgentTurnOutcome.NeedsInput)
        assertEquals(PlanTaskStatus.IN_PROGRESS, repo.find(before.id)!!.status)
        assertTrue(coord.tracker.isRunning())
    }

    @Test
    fun lateSuccessOrCancellationCannotFinishNewGeneration() = runBlocking {
        val old = PlanTurn()
        withContext(old) { coord.beginUserTask("Продолжить работу") }
        val id = repo.list().single().id
        coord.pauseCurrentTask(cancel = false)
        val current = PlanTurn()
        withContext(current) { coord.beginUserTask("Продолжить работу", id) }
        withContext(old) {
            coord.onAgentTurnFinished(AgentTurnOutcome.Completed)
            coord.interruptTurn("late")
        }
        assertTrue(coord.isLiveRun(id))
        assertEquals(PlanTaskStatus.IN_PROGRESS, repo.find(id)!!.status)
        coord.cancelFromOverlayStop()
        withContext(current) { coord.onAgentTurnFinished(AgentTurnOutcome.Completed) }
        coord.awaitDurablePlanWritesForTest()
        assertEquals(PlanTaskStatus.CANCELLED, repo.find(id)!!.status)
        val retry = coord.beginUserTask("Повтор", id)
        assertTrue(retry is ActionTransparencyCoordinator.BeginUserTaskResult.ResumeBlocked)
    }

    @Test
    fun legacyRowSurvivesRepeatedRestartsWithOneStepContext() = runBlocking {
        val file = File(tmp.root, PlanRepository.FILE_NAME)
        file.writeText(
            """[{"id":"legacy","title":"Дело","details":"Сделай дело",
               "status":"IN_PROGRESS","lastCompletedStep":"Открыто"}]""",
        )
        repeat(2) { PlanRepository(file).load() }
        val restored = PlanRepository(file).also { it.load() }
        val row = restored.list().single()
        assertEquals(PlanTaskStatus.PAUSED, row.status)
        val resumed = ActionTransparencyCoordinator(restored, {}, {})
        val text = resumed.buildResumeInstruction(row)
        assertEquals(1, Regex("Открыто").findAll(text).count())
        assertEquals(1, Regex.fromLiteral(PlanRepository.ORPHAN_RESTART_NOTE).findAll(text).count())
        resumed.beginUserTask(text, row.id)
        val running = restored.list().single()
        assertEquals("legacy", running.id)
        assertEquals("Сделай дело", running.details)
        assertEquals(PlanTaskStatus.IN_PROGRESS, running.status)
    }
}
