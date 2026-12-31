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

class ActionTransparencyPlanPersistTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var repo: PlanRepository
    private lateinit var spoken: MutableList<String>
    private lateinit var coord: ActionTransparencyCoordinator

    @Before
    fun setUp() {
        val file = File(tmp.root, PlanRepository.FILE_NAME)
        repo = PlanRepository(file)
        spoken = mutableListOf()
        coord = ActionTransparencyCoordinator(
            planRepository = repo,
            speakStep = { spoken += it },
            cancelAgent = {},
        )
    }

    @Test
    fun beginUserTask_persistsInProgressImmediately() = runBlocking {
        coord.beginUserTask("Отправь заметку маме")
        assertTrue(coord.tracker.isRunning())
        val tasks = repo.list()
        assertEquals(1, tasks.size)
        assertEquals(PlanTaskStatus.IN_PROGRESS, tasks.single().status)
        assertTrue(tasks.single().details.contains("заметку"))
    }

    @Test
    fun interruptActiveRun_persistsPausedWithLastStep() = runBlocking {
        coord.beginUserTask("Создай заметку о встрече")
        coord.noteToolStep("create_note", """{"title":"Встреча","body":"завтра"}""")
        coord.interruptActiveRun(reason = "cancellation")
        coord.awaitDurablePlanWritesForTest()
        val paused = repo.list().filter { it.status == PlanTaskStatus.PAUSED }
        assertEquals(1, paused.size)
        assertTrue(paused.single().details.contains("заметку"))
        assertTrue(!paused.single().lastCompletedStep.isNullOrBlank())
    }

    @Test
    fun onAgentTurnFinishedError_persistsPaused() = runBlocking {
        coord.beginUserTask("Открой заметки")
        coord.onAgentTurnFinished(ru.vox.core.agent.AgentTurnOutcome.Failed)
        coord.awaitDurablePlanWritesForTest()
        assertTrue(repo.list().any { it.status == PlanTaskStatus.PAUSED })
    }

    @Test
    fun beginUserTask_whilePaused_startsFreshRun() = runBlocking {
        coord.beginUserTask("Первая задача")
        coord.interruptActiveRun(reason = "user")
        coord.awaitDurablePlanWritesForTest()
        assertTrue(coord.tracker.isPaused() || !coord.tracker.isRunning())
        coord.beginUserTask("Вторая задача про заметку")
        assertTrue(coord.tracker.isRunning())
        assertEquals(
            "Вторая задача про заметку",
            coord.tracker.snapshot.value.instruction,
        )
        assertTrue(
            repo.list().any {
                it.details.contains("Вторая") &&
                    it.status == PlanTaskStatus.IN_PROGRESS
            },
        )
        assertTrue(
            repo.list().any {
                it.details.contains("Первая") &&
                    it.status == PlanTaskStatus.PAUSED
            },
        )
    }

    @Test
    fun prepareUiResume_doesNotSupersedeSameTask() = runBlocking {
        coord.beginUserTask("Задача для продолжения")
        val id = repo.list().single().id
        coord.interruptActiveRun(reason = "user")
        coord.awaitDurablePlanWritesForTest()
        val resume = coord.prepareUiResume(repo.find(id)!!)
        assertEquals(id, resume.planTaskId)
        // prepareUiResume must not flip the same row PAUSED via superseded_by_ui_resume
        assertEquals(PlanTaskStatus.PAUSED, repo.find(id)!!.status)
        coord.beginUserTask(resume.agentText, planTaskId = resume.planTaskId)
        assertEquals(1, repo.list().size)
        assertEquals(PlanTaskStatus.IN_PROGRESS, repo.find(id)!!.status)
    }

    @Test
    fun noteToolStep_speaksHumanPhrase() = runBlocking {
        coord.beginUserTask("Сделай заметку")
        spoken.clear()
        coord.noteToolStep("create_note", """{"title":"x","body":"hello"}""")
        assertTrue(spoken.isNotEmpty())
        assertTrue(spoken.any { !it.contains("create_note") })
        assertTrue(spoken.any { !it.contains("pkg=") })
    }
}
