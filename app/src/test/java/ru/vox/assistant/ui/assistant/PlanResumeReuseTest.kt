package ru.vox.assistant.ui.assistant

import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ru.vox.assistant.data.PlanRepository
import ru.vox.assistant.data.PlanTaskStatus

class PlanResumeReuseTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var repo: PlanRepository
    private lateinit var coord: ActionTransparencyCoordinator
    private var cancelCount = 0

    @Before
    fun setUp() {
        cancelCount = 0
        repo = PlanRepository(File(tmp.root, PlanRepository.FILE_NAME))
        coord = ActionTransparencyCoordinator(
            planRepository = repo,
            speakStep = {},
            cancelAgent = { cancelCount++ },
        )
    }

    @Test
    fun uiResume_reusesSameTaskId_noDuplicate() = runBlocking {
        coord.beginUserTask("Отправь погоду в Telegram")
        val id = repo.list().single().id
        coord.noteToolStep("get_weather", """{"city":"Москва"}""")
        coord.interruptActiveRun(reason = "user")
        coord.awaitDurablePlanWritesForTest()
        assertEquals(PlanTaskStatus.PAUSED, repo.find(id)!!.status)

        val resume = coord.prepareUiResume(repo.find(id)!!)
        assertEquals(id, resume.planTaskId)
        assertTrue(resume.agentText.contains("Уже сделано ранее"))

        // Simulate AgentSessionController.submit(agentText, planTaskId)
        coord.beginUserTask(resume.agentText, planTaskId = resume.planTaskId)

        assertEquals(1, repo.list().size)
        assertEquals(id, repo.list().single().id)
        assertEquals(PlanTaskStatus.IN_PROGRESS, repo.list().single().status)
        assertFalse(
            "details must not nest resume annotations",
            repo.list().single().details.contains("Уже сделано ранее"),
        )
        assertEquals(
            "Отправь погоду в Telegram",
            coord.tracker.snapshot.value.instruction,
        )
    }

    @Test
    fun uiResume_twice_doesNotStackAnnotationsInDetails() = runBlocking {
        val task = repo.add(
            title = "Погода",
            details = "Отправь погоду",
            status = PlanTaskStatus.PAUSED,
            lastCompletedStep = "Открыл Telegram",
        ).requireOk()
        val first = coord.prepareUiResume(task)
        coord.beginUserTask(first.agentText, planTaskId = first.planTaskId)
        coord.interruptActiveRun(reason = "user")
        coord.awaitDurablePlanWritesForTest()

        val second = coord.prepareUiResume(repo.find(task.id)!!)
        coord.beginUserTask(second.agentText, planTaskId = second.planTaskId)

        assertEquals(1, repo.list().size)
        val details = repo.list().single().details
        assertEquals("Отправь погоду", details)
        assertEquals(1, Regex("Уже сделано ранее").findAll(second.agentText).count())
    }

    @Test
    fun voiceResume_reusesSameTaskId() = runBlocking {
        val task = repo.add(
            title = "Заметка",
            details = "Создай заметку",
            status = PlanTaskStatus.PAUSED,
            lastCompletedStep = "Открыл приложение",
        ).requireOk()
        val result = coord.resumePlanTask(task.id)
        assertTrue(result is ru.vox.core.agent.ToolResult.Ok)
        assertEquals(1, repo.list().size)
        assertEquals(PlanTaskStatus.IN_PROGRESS, repo.find(task.id)!!.status)
        assertEquals(task.id, coord.tracker.snapshot.value.planTaskId)
    }

    @Test
    fun beginUserTask_withPlanTaskId_completesSameRow() = runBlocking {
        val task = repo.add(
            title = "TG",
            details = "Отправь в Telegram",
            status = PlanTaskStatus.PAUSED,
        ).requireOk()
        coord.beginUserTask("Отправь в Telegram\nУже сделано ранее: x.", planTaskId = task.id)
        coord.onAgentTurnFinished(ru.vox.core.agent.AgentTurnOutcome.Completed)
        coord.awaitDurablePlanWritesForTest()
        assertEquals(1, repo.list().size)
        assertEquals(PlanTaskStatus.COMPLETED, repo.find(task.id)!!.status)
    }

    @Test
    fun deletePaused_removesTask() = runBlocking {
        val task = repo.add(
            title = "A",
            details = "do A",
            status = PlanTaskStatus.PAUSED,
        ).requireOk()
        assertTrue(coord.deletePlanTaskFromUi(task.id).isOk)
        assertTrue(repo.list().isEmpty())
    }

    @Test
    fun deleteInProgress_cancelsRunAndRemoves() = runBlocking {
        coord.beginUserTask("Активная задача")
        val id = repo.list().single().id
        assertTrue(coord.tracker.isRunning())
        assertTrue(coord.deletePlanTaskFromUi(id).isOk)
        assertTrue(repo.list().isEmpty())
        assertFalse(coord.tracker.isActive())
        assertTrue(cancelCount >= 1)
    }

    @Test
    fun stripResumeAnnotations_removesStackedBlocks() {
        val polluted = """
            Отправь заметку с погодой
            Уже сделано ранее: шаг 1. Продолжи со следующего шага, не повторяя завершённое.
            Уже сделано ранее: шаг 2. Продолжи со следующего шага, не повторяя завершённое.
        """.trimIndent()
        val clean = ActionTransparencyCoordinator.stripResumeAnnotations(polluted)
        assertEquals("Отправь заметку с погодой", clean)
        assertFalse(clean.contains("Уже сделано ранее"))
    }
}
