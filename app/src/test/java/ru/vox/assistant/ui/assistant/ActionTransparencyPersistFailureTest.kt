package ru.vox.assistant.ui.assistant

import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ru.vox.assistant.data.ControllablePlanFileSystem
import ru.vox.assistant.data.PlanMutationResult
import ru.vox.assistant.data.PlanRepository
import ru.vox.assistant.data.PlanTaskStatus
import ru.vox.core.agent.AgentTurnOutcome
import ru.vox.core.agent.ToolResult

class ActionTransparencyPersistFailureTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var fs: ControllablePlanFileSystem
    private lateinit var repo: PlanRepository
    private lateinit var coord: ActionTransparencyCoordinator

    @Before
    fun setUp() {
        TelegramResumeSendGuard.reset()
        AssistRuntime.resumeGuardAllowAsk = false
        fs = ControllablePlanFileSystem()
        repo = PlanRepository(File(tmp.root, PlanRepository.FILE_NAME), fs)
        coord = ActionTransparencyCoordinator(
            planRepository = repo,
            speakStep = {},
            cancelAgent = {},
        )
    }

    @Test
    fun addPlanTask_persistFailed_doesNotClaimAdded() = runBlocking {
        fs.failNextWrite = true
        val result = coord.addPlanTask("T", "D", null)
        assertTrue(result is ToolResult.Err)
        assertTrue(repo.list().isEmpty())
    }

    @Test
    fun editPlanTask_notFound_distinctFromPersistFailed() = runBlocking {
        assertTrue(coord.editPlanTask("missing", "a", "b", null) is ToolResult.Err)
        val task = repo.add(title = "T", details = "D").requireOk()
        fs.failNextWrite = true
        val failed = coord.editPlanTask(task.id, title = "X", details = null, note = null)
        assertTrue(failed is ToolResult.Err)
        assertTrue((failed as ToolResult.Err).message.contains("сохранить"))
        assertEquals("T", repo.find(task.id)!!.title)
    }

    @Test
    fun deletePlanTask_persistFailed_keepsGuard() = runBlocking {
        val task = repo.add(title = "T", details = "D").requireOk()
        TelegramResumeSendGuard.noteUnconfirmed("chat", "text", planTaskId = task.id)
        fs.failNextWrite = true
        val result = coord.deletePlanTask(task.id)
        assertTrue(result is ToolResult.Err)
        assertNotNull(repo.find(task.id))
        assertNotNull(TelegramResumeSendGuard.blockReason("chat", "text"))
    }

    @Test
    fun beginUserTask_addPersistFailed_runsWithEphemeralId() = runBlocking {
        fs.failNextWrite = true
        val begun = coord.beginUserTask("который час")
        assertTrue(begun is ActionTransparencyCoordinator.BeginUserTaskResult.Started)
        val started = begun as ActionTransparencyCoordinator.BeginUserTaskResult.Started
        assertFalse(started.savedToPlan)
        assertTrue(started.planTaskId.startsWith("ephemeral-"))
        assertTrue(coord.tracker.isRunning())
        assertTrue(repo.list().isEmpty())
        assertTrue(started.notice!!.contains("не сохранена"))
        val notice = coord.consumeUserNotice()
        assertTrue(notice!!.contains("не сохранена"))
        assertTrue(coord.consumeUserNotice() == null)
    }

    @Test
    fun beginUserTask_addPersistFailed_doesNotReusePreviousTaskId() = runBlocking {
        coord.beginUserTask("первая")
        val previousId = repo.list().single().id
        coord.onAgentTurnFinished(AgentTurnOutcome.Completed)
        coord.awaitDurablePlanWritesForTest()
        fs.failNextWrite = true
        val begun = coord.beginUserTask("который час")
        val started = begun as ActionTransparencyCoordinator.BeginUserTaskResult.Started
        assertTrue(started.planTaskId.startsWith("ephemeral-"))
        assertTrue(started.planTaskId != previousId)
        assertEquals(started.planTaskId, coord.tracker.snapshot.value.planTaskId)
        assertEquals(PlanTaskStatus.COMPLETED, repo.find(previousId)!!.status)
    }

    @Test
    fun rearmCurrentRun_resumePersistFailed_doesNotStart() = runBlocking {
        coord.beginUserTask("Длинная")
        val id = repo.list().single().id
        coord.onAgentTurnFinished(AgentTurnOutcome.Exhausted)
        coord.awaitDurablePlanWritesForTest()
        assertEquals(PlanTaskStatus.PAUSED, repo.find(id)!!.status)
        fs.failNextWrite = true
        val rearmed = coord.rearmCurrentRun()
        assertTrue(rearmed is ActionTransparencyCoordinator.BeginUserTaskResult.ResumeBlocked)
        assertFalse(coord.tracker.isRunning())
        assertEquals(PlanTaskStatus.PAUSED, repo.find(id)!!.status)
    }

    @Test
    fun beginUserTask_resumePersistFailed_doesNotStart() = runBlocking {
        val task = repo.add(
            title = "P",
            details = "do",
            status = PlanTaskStatus.PAUSED,
        ).requireOk()
        TelegramResumeSendGuard.noteUnconfirmed("chat", "text", planTaskId = task.id)
        fs.failNextWrite = true
        val begun = coord.beginUserTask("do", planTaskId = task.id)
        assertTrue(begun is ActionTransparencyCoordinator.BeginUserTaskResult.ResumeBlocked)
        assertFalse(coord.tracker.isRunning())
        assertEquals(PlanTaskStatus.PAUSED, repo.find(task.id)!!.status)
        assertNotNull(TelegramResumeSendGuard.blockReason("chat", "text", planTaskId = task.id))
    }

    @Test
    fun markCompleted_persistFailed_leavesPlanInProgress() = runBlocking {
        coord.beginUserTask("Отправь маме")
        val id = repo.list().single().id
        fs.failNextWrite = true
        coord.onAgentTurnFinished(AgentTurnOutcome.Completed)
        coord.awaitDurablePlanWritesForTest()
        // Completed was not committed — last disk snapshot stays IN_PROGRESS.
        assertEquals(PlanTaskStatus.IN_PROGRESS, repo.find(id)!!.status)
        assertTrue(coord.canResumeTask(repo.find(id)!!))
        val notice = coord.consumeUserNotice()
        assertTrue(notice!!.contains("Действие выполнено"))
        assertTrue(notice.contains("отметку в плане сохранить не удалось"))
    }

    @Test
    fun markCancelled_persistFailed_keepsGuard() = runBlocking {
        coord.beginUserTask("Отправь")
        val id = repo.list().single().id
        TelegramResumeSendGuard.noteUnconfirmed("chat", "text", planTaskId = id)
        fs.failNextWrite = true
        assertTrue(coord.cancelFromOverlayStop())
        coord.awaitDurablePlanWritesForTest()
        assertEquals(PlanTaskStatus.IN_PROGRESS, repo.find(id)!!.status)
        assertNotNull(TelegramResumeSendGuard.blockReason("chat", "text"))
        assertTrue(coord.consumeUserNotice()!!.contains("Остановка не сохранена"))
    }

    @Test
    fun persistUnconfirmed_persistFailed_keepsMemoryGuard() = runBlocking {
        coord.beginUserTask("tg")
        val id = repo.list().single().id
        TelegramResumeSendGuard.noteUnconfirmed("c", "t", planTaskId = id)
        fs.failNextWrite = true
        coord.persistUnconfirmedTelegramSends()
        assertNotNull(TelegramResumeSendGuard.blockReason("c", "t"))
        assertTrue(repo.find(id)!!.unconfirmedTelegramSends.isEmpty())
    }

    @Test
    fun resumePlanTask_persistFailed_returnsErr() = runBlocking {
        val task = repo.add(
            title = "P",
            details = "do",
            status = PlanTaskStatus.PAUSED,
        ).requireOk()
        fs.failNextWrite = true
        val result = coord.resumePlanTask(task.id)
        assertTrue(result is ToolResult.Err)
        assertEquals(PlanTaskStatus.PAUSED, repo.find(task.id)!!.status)
        assertFalse(coord.tracker.isRunning())
    }

    @Test
    fun interruptActiveRun_persistFailed_hidesWithoutCrash() = runBlocking {
        coord.beginUserTask("Работа")
        assertTrue(coord.tracker.isRunning())
        fs.failNextWrite = true
        coord.interruptActiveRun(reason = "user")
        coord.awaitDurablePlanWritesForTest()
        // Status may remain IN_PROGRESS (pause not saved); must not throw.
        assertEquals(PlanTaskStatus.IN_PROGRESS, repo.list().single().status)
        assertTrue(coord.canResumeTask(repo.list().single()))
        assertTrue(coord.consumeUserNotice()!!.contains("паузу"))
    }

    @Test
    fun deletePlanTaskFromUi_persistFailed_returnsTypedFailure() = runBlocking {
        val task = repo.add(title = "X", details = "x").requireOk()
        fs.failNextWrite = true
        val result = coord.deletePlanTaskFromUi(task.id)
        assertTrue(result is PlanMutationResult.PersistFailed)
        assertNotNull(repo.find(task.id))
    }

    @Test
    fun deletePersistFailed_leavesLiveTracker() = runBlocking {
        coord.beginUserTask("Активная")
        val id = repo.list().single().id
        fs.failNextWrite = true
        val result = coord.deletePlanTaskFromUi(id)
        assertTrue(result is PlanMutationResult.PersistFailed)
        assertTrue(coord.tracker.isRunning())
        assertEquals(PlanTaskStatus.IN_PROGRESS, repo.find(id)!!.status)
    }

    @Test
    fun interruptedInProgress_isResumable() = runBlocking {
        val task = repo.add(
            title = "Stuck",
            details = "run",
            status = PlanTaskStatus.IN_PROGRESS,
        ).requireOk()
        assertTrue(coord.canResumeTask(task))
        coord.beginUserTask("run", planTaskId = task.id)
        assertFalse(coord.canResumeTask(repo.find(task.id)!!))
    }

    @Test
    fun unsavedTask_completionKeepsSingleStartNotice() = runBlocking {
        fs.failNextWrite = true
        coord.beginUserTask("который час")
        coord.onAgentTurnFinished(AgentTurnOutcome.Completed)
        val notice = coord.consumeUserNotice()
        assertTrue(notice!!.contains("не сохранена"))
        assertFalse(notice.contains("отметку в плане"))
        assertTrue(coord.consumeUserNotice() == null)
    }

    @Test
    fun deletedPlanTaskId_reportsNotFound() = runBlocking {
        val begun = coord.beginUserTask("do", planTaskId = "missing-id")
        val blocked = begun as ActionTransparencyCoordinator.BeginUserTaskResult.ResumeBlocked
        assertTrue(blocked.notice.contains("не найдена"))
        assertFalse(blocked.notice.contains("сохранить"))
    }

    @Test
    fun staleNotice_isClearedOnNextBegin() = runBlocking {
        coord.beginUserTask("первая")
        fs.failNextWrite = true
        coord.onAgentTurnFinished(AgentTurnOutcome.Completed)
        coord.awaitDurablePlanWritesForTest()
        assertNotNull(coord.consumeUserNotice())
        coord.beginUserTask("вторая")
        assertTrue(coord.consumeUserNotice() == null)
    }

    @Test
    fun resumeBeginUserTask_keepsUnsavedGuard() = runBlocking {
        assertGuardSurvivesResume { id ->
            coord.beginUserTask("do", planTaskId = id)
        }
    }

    @Test
    fun resumePlanTask_keepsUnsavedGuard() = runBlocking {
        assertGuardSurvivesResume { id ->
            val result = coord.resumePlanTask(id)
            assertTrue(result is ToolResult.Ok)
        }
    }

    @Test
    fun matchInProgressResume_failedWriteBlocksAgent() = runBlocking {
        val task = repo.add("P", "do", status = PlanTaskStatus.IN_PROGRESS).requireOk()
        TelegramResumeSendGuard.noteUnconfirmed("chat", "text", planTaskId = task.id)
        fs.failNextWrite = true
        assertTrue(
            coord.beginUserTask(
                "do",
            ) is ActionTransparencyCoordinator.BeginUserTaskResult.ResumeBlocked,
        )
        assertFalse(coord.tracker.isRunning())
        assertNotNull(TelegramResumeSendGuard.blockReason("chat", "text", task.id))
    }

    @Test
    fun voicePlanTools_retryReadWithoutReportingEmptyPlan() = runBlocking {
        val task = repo.add("P", "do", status = PlanTaskStatus.PAUSED).requireOk()
        fs.failReads = true
        fs.failReadNameContains = PlanRepository.FILE_NAME
        fun reopen() = ActionTransparencyCoordinator(
            PlanRepository(File(tmp.root, PlanRepository.FILE_NAME), fs),
            {},
            {},
        )
        val list = reopen()
        val resume = reopen()
        assertTrue(list.listPlanTasks() is ToolResult.Err)
        assertTrue(resume.resumePlanTask(null) is ToolResult.Err)
        fs.failReads = false
        assertTrue((list.listPlanTasks() as ToolResult.Ok).output.contains(task.id))
        assertTrue(resume.resumePlanTask(null) is ToolResult.Ok)
        assertEquals(task.id, resume.activePlanTaskId())
    }

    @Test
    fun matchInProgressResume_keepsUnsavedGuard() = runBlocking {
        assertGuardSurvivesResume {
            coord.beginUserTask("do")
        }
    }

    @Test
    fun resume_doesNotRestoreVerifiedGuardFromStaleDisk() = runBlocking {
        val task = repo.add(
            title = "P",
            details = "do",
            status = PlanTaskStatus.PAUSED,
        ).requireOk()
        TelegramResumeSendGuard.noteUnconfirmed("chat", "text", planTaskId = task.id)
        repo.setUnconfirmedTelegramSends(
            task.id,
            TelegramResumeSendGuard.snapshotForPlan(task.id),
        ).requireOk()
        TelegramResumeSendGuard.noteVerified("chat", "text", planTaskId = task.id)
        fs.failNextWrite = true
        repo.setUnconfirmedTelegramSends(task.id, emptyList())
        assertTrue(repo.find(task.id)!!.unconfirmedTelegramSends.isNotEmpty())
        coord.beginUserTask("do", planTaskId = task.id)
        assertTrue(
            TelegramResumeSendGuard.blockReason("chat", "text", planTaskId = task.id) == null,
        )
        assertTrue(repo.find(task.id)!!.unconfirmedTelegramSends.isEmpty())
    }

    @Test
    fun ephemeralPause_writesExactlyOneRow() = runBlocking {
        fs.failNextWrite = true
        coord.beginUserTask("который час")
        coord.interruptActiveRun(reason = "user")
        coord.awaitDurablePlanWritesForTest()
        assertEquals(1, repo.list().size)
        coord.interruptActiveRun(reason = "again")
        coord.awaitDurablePlanWritesForTest()
        assertEquals(1, repo.list().size)
    }

    @Test
    fun settleRunningEphemeral_writesExactlyOneRow() = runBlocking {
        fs.failNextWrite = true
        coord.beginUserTask("первая без записи")
        coord.beginUserTask("вторая задача")
        coord.awaitDurablePlanWritesForTest()
        assertEquals(1, repo.list().count { it.details.contains("первая") })
    }

    @Test
    fun pausedEphemeralTurnFinished_writesExactlyOneRow() = runBlocking {
        fs.failNextWrite = true
        coord.beginUserTask("пауза")
        coord.interruptActiveRun(reason = "user")
        coord.awaitDurablePlanWritesForTest()
        coord.onAgentTurnFinished(AgentTurnOutcome.Failed)
        coord.awaitDurablePlanWritesForTest()
        assertEquals(1, repo.list().size)
    }

    @Test
    fun settlePausedEphemeral_writesExactlyOneRow() = runBlocking {
        fs.failNextWrite = true
        coord.beginUserTask("пауза")
        coord.interruptActiveRun(reason = "user")
        coord.awaitDurablePlanWritesForTest()
        coord.beginUserTask("другая")
        coord.awaitDurablePlanWritesForTest()
        assertEquals(1, repo.list().count { it.details.contains("пауза") })
    }

    @Test
    fun rearmPausedEphemeral_doesNotAddSecondRow() = runBlocking {
        fs.failNextWrite = true
        coord.beginUserTask("пауза")
        coord.interruptActiveRun(reason = "user")
        coord.awaitDurablePlanWritesForTest()
        assertEquals(1, repo.list().size)
        val rearmed = coord.rearmCurrentRun()
        assertTrue(rearmed is ActionTransparencyCoordinator.BeginUserTaskResult.Started)
        assertEquals(1, repo.list().size)
    }

    private suspend fun assertGuardSurvivesResume(resume: suspend (String) -> Unit) {
        val task = repo.add(
            title = "P",
            details = "do",
            status = PlanTaskStatus.IN_PROGRESS,
        ).requireOk()
        TelegramResumeSendGuard.noteUnconfirmed("chat", "text", planTaskId = task.id)
        fs.failNextWrite = true
        repo.setUnconfirmedTelegramSends(
            task.id,
            TelegramResumeSendGuard.snapshotForPlan(task.id),
        )
        fs.failNextWrite = true
        repo.savePausedFromRun(
            instruction = "do",
            title = "P",
            lastCompletedStep = "step",
            existingTaskId = task.id,
            unconfirmedTelegramSends = TelegramResumeSendGuard.snapshotForPlan(task.id),
        )
        assertTrue(repo.find(task.id)!!.unconfirmedTelegramSends.isEmpty())
        resume(task.id)
        assertNotNull(TelegramResumeSendGuard.blockReason("chat", "text", planTaskId = task.id))
        assertTrue(repo.find(task.id)!!.unconfirmedTelegramSends.isNotEmpty())
    }
}
