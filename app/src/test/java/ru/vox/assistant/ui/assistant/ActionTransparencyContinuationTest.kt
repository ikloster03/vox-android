package ru.vox.assistant.ui.assistant

import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ru.vox.assistant.data.PlanRepository
import ru.vox.assistant.data.PlanTaskStatus
import ru.vox.core.agent.AgentTurnOutcome

class ActionTransparencyContinuationTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var repo: PlanRepository
    private lateinit var coord: ActionTransparencyCoordinator

    @Before
    fun setUp() {
        repo = PlanRepository(File(tmp.root, PlanRepository.FILE_NAME))
        coord = ActionTransparencyCoordinator(
            planRepository = repo,
            speakStep = {},
            cancelAgent = {},
        )
    }

    @Test
    fun exhaustedThenCompletedWithoutRearm_mustNotStayTheBug() = runBlocking {
        coord.beginUserTask("Длинная задача")
        val id = repo.list().single().id
        coord.onAgentTurnFinished(AgentTurnOutcome.Exhausted)
        coord.awaitDurablePlanWritesForTest()
        assertEquals(PlanTaskStatus.PAUSED, repo.find(id)!!.status)
        // Continuation reply must re-arm the same Plan row before the final outcome.
        coord.rearmCurrentRun()
        assertEquals(1, repo.list().size)
        assertEquals(PlanTaskStatus.IN_PROGRESS, repo.find(id)!!.status)
        assertTrue(coord.tracker.isRunning())
        coord.onAgentTurnFinished(AgentTurnOutcome.Completed)
        coord.awaitDurablePlanWritesForTest()
        assertEquals(PlanTaskStatus.COMPLETED, repo.find(id)!!.status)
    }

    @Test
    fun declineContinuation_leavesPaused() = runBlocking {
        coord.beginUserTask("Длинная задача")
        val id = repo.list().single().id
        coord.onAgentTurnFinished(AgentTurnOutcome.Exhausted)
        coord.awaitDurablePlanWritesForTest()
        coord.onAgentTurnFinished(AgentTurnOutcome.Rejected)
        coord.awaitDurablePlanWritesForTest()
        assertEquals(PlanTaskStatus.PAUSED, repo.find(id)!!.status)
    }

    @Test
    fun unrelatedNewRequest_doesNotTouchPausedEntry() = runBlocking {
        coord.beginUserTask("Первая задача")
        val firstId = repo.list().single().id
        coord.onAgentTurnFinished(AgentTurnOutcome.Exhausted)
        coord.awaitDurablePlanWritesForTest()
        coord.beginUserTask("Совершенно другая задача")
        assertEquals(PlanTaskStatus.PAUSED, repo.find(firstId)!!.status)
        assertEquals(2, repo.list().size)
        assertTrue(repo.list().any { it.id != firstId && it.status == PlanTaskStatus.IN_PROGRESS })
    }

    @Test
    fun confirmationAfterPause_rearmThenCompleted() = runBlocking {
        coord.beginUserTask("Удали факт")
        val id = repo.list().single().id
        coord.onAgentTurnFinished(AgentTurnOutcome.NeedsInput)
        coord.interruptActiveRun(reason = "user")
        coord.awaitDurablePlanWritesForTest()
        assertEquals(PlanTaskStatus.PAUSED, repo.find(id)!!.status)
        coord.rearmCurrentRun()
        coord.onAgentTurnFinished(AgentTurnOutcome.Completed)
        coord.awaitDurablePlanWritesForTest()
        assertEquals(PlanTaskStatus.COMPLETED, repo.find(id)!!.status)
        assertEquals(1, repo.list().size)
    }
}
