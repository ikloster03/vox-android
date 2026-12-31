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
import ru.vox.assistant.data.ControllablePlanFileSystem
import ru.vox.assistant.data.PlanConsentSnapshot
import ru.vox.assistant.data.PlanMutationResult
import ru.vox.assistant.data.PlanRepository
import ru.vox.assistant.data.PlanTaskStatus
import ru.vox.core.agent.AgentOrchestrator
import ru.vox.core.agent.AgentTurnOutcome
import ru.vox.core.agent.BuiltinTools
import ru.vox.core.agent.ConfirmationGuard
import ru.vox.core.agent.SensitiveCallPrep
import ru.vox.core.agent.ToolResult
import ru.vox.core.agent.ToolSensitivity
import ru.vox.core.llm.ChatMessage
import ru.vox.core.llm.LlmProvider
import ru.vox.core.llm.LlmRequest
import ru.vox.core.llm.LlmResponse
import ru.vox.core.llm.LlmResult
import ru.vox.core.llm.ToolCall
import ru.vox.core.llm.ToolFunctionCall

class PlanMutationDisambiguationTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var fs: ControllablePlanFileSystem
    private lateinit var repo: PlanRepository
    private lateinit var coord: ActionTransparencyCoordinator
    private var cancelCount = 0

    @Before
    fun setUp() {
        cancelCount = 0
        TelegramResumeSendGuard.reset()
        AssistRuntime.resumeGuardAllowAsk = false
        fs = ControllablePlanFileSystem()
        repo = PlanRepository(File(tmp.root, PlanRepository.FILE_NAME), fs)
        coord = ActionTransparencyCoordinator(
            planRepository = repo,
            speakStep = {},
            cancelAgent = { cancelCount++ },
        )
    }

    @Test
    fun edit_ambiguousKupit_leavesBothUntouched() = runBlocking {
        repo.add(title = "Купить молоко", details = "а").requireOk()
        repo.add(title = "Купить билеты", details = "б").requireOk()
        val result = coord.editPlanTask("купить", title = "X", details = null, note = null)
        assertTrue(result is ToolResult.NeedsClarification)
        val q = (result as ToolResult.NeedsClarification).question
        assertTrue(q.contains("несколько"))
        assertFalse(q.contains("id="))
        assertEquals(2, result.choiceIds.size)
        assertTrue(result.agentHint == null)
        assertEquals(2, repo.list().size)
        assertTrue(repo.list().none { it.title == "X" })
    }

    @Test
    fun deletePrompt_distinguishesSameTitleWithoutReadingTheWholeTask() = runBlocking {
        val a = repo.add("Купить", "молоко").requireOk()
        val b = repo.add("Купить", "билеты на вечерний поезд, закрытая часть").requireOk()
        assertTrue(PlanTargetSpeech.deletionLabel(a).contains("молоко"))
        val ready = coord.prepareDeleteConfirmation(
            """{"id":"${b.id}"}""",
            "",
        ) as SensitiveCallPrep.Ready
        assertTrue(ready.summary.contains("билеты"))
        assertFalse(ready.summary.contains("закрытая часть"))
        assertFalse(ready.summary.contains(b.id))
    }

    @Test
    fun delete_prepare_ambiguous_doesNotPublishConsent() = runBlocking {
        repo.add(title = "Купить молоко", details = "а").requireOk()
        repo.add(title = "Купить билеты", details = "б").requireOk()
        val prep = coord.prepareDeleteConfirmation(
            """{"id_or_title":"купить"}""",
            "Удалить задачу из плана: купить",
        )
        assertTrue(prep is SensitiveCallPrep.Clarify)
        assertEquals(2, repo.list().size)
    }

    @Test
    fun delete_confirmedTargetGone_twinWithSameTitleUntouched() = runBlocking {
        val first = repo.add(title = "Цель", details = "старая").requireOk()
        val consent = PlanConsentSnapshot.of(first)
        repo.delete(first.id).requireOk()
        val twin = repo.add(title = "Цель", details = "новая").requireOk()
        val result = coord.deletePlanTask(
            consent.id,
            confirmedTitle = consent.title,
            confirmedDetails = consent.details,
        )
        assertTrue(result is ToolResult.Err)
        assertTrue((result as ToolResult.Err).message.contains("снова"))
        assertEquals(twin.id, repo.list().single().id)
        assertEquals("новая", repo.find(twin.id)!!.details)
    }

    @Test
    fun delete_renameBetweenPromptAndYes_isStale() = runBlocking {
        val task = repo.add(title = "Было", details = "d").requireOk()
        val consent = PlanConsentSnapshot.of(task)
        repo.edit(id = task.id, title = "Стало").requireOk()
        val result = coord.deletePlanTask(
            consent.id,
            confirmedTitle = consent.title,
            confirmedDetails = consent.details,
        )
        assertTrue(result is ToolResult.Err)
        assertTrue((result as ToolResult.Err).message.contains("изменилась"))
        assertEquals("Стало", repo.find(task.id)!!.title)
    }

    @Test
    fun delete_statusOnlyChange_stillDeletes() = runBlocking {
        val task = repo.add(title = "T", details = "D").requireOk()
        val consent = PlanConsentSnapshot.of(task)
        repo.markInProgress(task.id).requireOk()
        val result = coord.deletePlanTask(
            consent.id,
            confirmedTitle = consent.title,
            confirmedDetails = consent.details,
        )
        assertTrue(result is ToolResult.Ok)
        assertTrue(repo.list().isEmpty())
    }

    @Test
    fun uiDelete_staleId_doesNotFuzzyMatch() = runBlocking {
        val gone = repo.add(title = "Жертва", details = "x").requireOk()
        val consent = PlanConsentSnapshot.of(gone)
        repo.delete(gone.id).requireOk()
        repo.add(title = "Жертва", details = "другая").requireOk()
        val result = coord.deletePlanTaskFromUi(consent.id, consent)
        assertTrue(result is PlanMutationResult.NotFound)
        assertEquals(1, repo.list().size)
    }

    @Test
    fun deleteActiveRun_byVoice_stopsOnlyThatRun() = runBlocking {
        coord.beginUserTask("Активная")
        val id = repo.list().single().id
        assertTrue(coord.tracker.isRunning())
        val consent = PlanConsentSnapshot.of(repo.find(id)!!)
        val result = coord.deletePlanTask(id, consent.title, consent.details)
        assertTrue(result is ToolResult.Ok)
        assertFalse(coord.tracker.isActive())
        assertTrue(cancelCount >= 1)
        assertTrue(repo.list().isEmpty())
    }

    @Test
    fun deletePausedRun_byUi_clearsOverlayPath() = runBlocking {
        val task = repo.add(
            title = "P",
            details = "do",
            status = PlanTaskStatus.PAUSED,
        ).requireOk()
        coord.beginUserTask(task.details, planTaskId = task.id)
        coord.interruptActiveRun("user")
        coord.awaitDurablePlanWritesForTest()
        assertEquals(PlanTaskStatus.PAUSED, repo.find(task.id)!!.status)
        val consent = PlanConsentSnapshot.of(repo.find(task.id)!!)
        assertTrue(coord.deletePlanTaskFromUi(task.id, consent).isOk)
        assertTrue(repo.list().isEmpty())
        assertFalse(coord.tracker.isActive())
    }

    @Test
    fun deleteOtherTask_whileRunActive_keepsRun() = runBlocking {
        coord.beginUserTask("Живая")
        val liveId = repo.list().single().id
        val other = repo.add(title = "Другая", details = "удали меня").requireOk()
        val consent = PlanConsentSnapshot.of(other)
        assertTrue(coord.deletePlanTask(other.id, consent.title, consent.details) is ToolResult.Ok)
        assertTrue(coord.tracker.isRunning())
        assertEquals(liveId, coord.tracker.snapshot.value.planTaskId)
        assertEquals(liveId, repo.list().single().id)
        assertEquals(0, cancelCount)
    }

    @Test
    fun delete_persistFailed_keepsRunAndGuard() = runBlocking {
        coord.beginUserTask("Живая")
        val id = repo.list().single().id
        TelegramResumeSendGuard.noteUnconfirmed("chat", "text", planTaskId = id)
        val consent = PlanConsentSnapshot.of(repo.find(id)!!)
        fs.failNextWrite = true
        val result = coord.deletePlanTask(id, consent.title, consent.details)
        assertTrue(result is ToolResult.Err)
        assertTrue(coord.tracker.isRunning())
        assertNotNullGuard(id)
        assertEquals(id, repo.find(id)?.id)
    }

    @Test
    fun resume_ambiguous_asks_noResume() = runBlocking {
        repo.add(title = "Купить молоко", details = "a", status = PlanTaskStatus.PAUSED).requireOk()
        repo.add(title = "Купить билеты", details = "b", status = PlanTaskStatus.PAUSED).requireOk()
        val result = coord.resumePlanTask("купить")
        assertTrue(result is ToolResult.NeedsClarification)
        assertTrue(repo.list().all { it.status == PlanTaskStatus.PAUSED })
        assertFalse(coord.tracker.isActive())
    }

    @Test
    fun resume_withoutLabel_keepsLatestPaused() = runBlocking {
        repo.add(title = "Старая", details = "a", status = PlanTaskStatus.PAUSED, nowMs = 1)
            .requireOk()
        val latest = repo.add(
            title = "Новая",
            details = "b",
            status = PlanTaskStatus.PAUSED,
            nowMs = 2,
        ).requireOk()
        val result = coord.resumePlanTask(null)
        assertTrue(result is ToolResult.Ok)
        assertEquals(latest.id, coord.tracker.snapshot.value.planTaskId)
    }

    @Test
    fun chooseThenConfirm_endToEnd_deletesChosenOnly() = runBlocking {
        val first = repo.add(title = "Купить молоко", details = "магазин").requireOk()
        val second = repo.add(title = "Купить билеты", details = "вокзал").requireOk()
        val registry = ru.vox.core.agent.BuiltinTools.defaultRegistry(
            deletePlanTask = { id, title, details ->
                coord.deletePlanTask(id, title, details)
            },
        )
        val guard = ConfirmationGuard()
        val llm = ScriptedLlm(
            toolCallResult(
                "c1",
                BuiltinTools.DELETE_PLAN_TASK,
                """{"id_or_title":"купить"}""",
            ),
            toolCallResult(
                "c2",
                BuiltinTools.DELETE_PLAN_TASK,
                """{"id_or_title":"${first.id}"}""",
            ),
            LlmResult.Success(
                LlmResponse(message = ChatMessage(role = "assistant", content = "готово")),
            ),
        )
        val orch = AgentOrchestrator(
            llm = llm,
            registry = registry,
            confirmationGuard = guard,
            sensitiveCallPreparer = { name, args, summary ->
                if (name == BuiltinTools.DELETE_PLAN_TASK) {
                    coord.prepareDeleteConfirmation(args, summary)
                } else {
                    SensitiveCallPrep.Passthrough
                }
            },
        )
        val clarify = orch.handleUserText("удали купить")
        assertTrue(clarify.awaitingClarification)
        assertEquals(AgentTurnOutcome.NeedsInput, clarify.outcome)
        assertEquals(2, repo.list().size)
        assertEquals(null, guard.pending)

        val pending = orch.handleUserText("первую")
        assertTrue(pending.awaitingConfirmation)
        assertTrue(pending.confirmationSummary!!.contains("Купить молоко"))
        assertFalse(pending.confirmationSummary!!.contains(first.id))
        assertEquals(AgentTurnOutcome.NeedsInput, pending.outcome)

        val done = orch.handleUserText("подтверждаю")
        assertEquals(AgentTurnOutcome.Completed, done.outcome)
        assertTrue(
            done.assistantText!!.contains("Купить молоко") ||
                done.toolOutputs.any { it.contains("Удалил") },
        )
        assertEquals(listOf(second.id), repo.list().map { it.id })
        assertEquals(
            ToolSensitivity.SENSITIVE,
            registry.get(BuiltinTools.DELETE_PLAN_TASK)!!.sensitivity,
        )
    }

    @Test
    fun refusal_doesNotDelete() = runBlocking {
        val task = repo.add(title = "Уникальная", details = "d").requireOk()
        val registry = ru.vox.core.agent.BuiltinTools.defaultRegistry(
            deletePlanTask = { id, title, details ->
                coord.deletePlanTask(id, title, details)
            },
        )
        val guard = ConfirmationGuard()
        val llm = ScriptedLlm(
            toolCallResult(
                "c1",
                BuiltinTools.DELETE_PLAN_TASK,
                """{"id_or_title":"Уникальная"}""",
            ),
        )
        val orch = AgentOrchestrator(
            llm = llm,
            registry = registry,
            confirmationGuard = guard,
            sensitiveCallPreparer = { name, args, summary ->
                coord.prepareDeleteConfirmation(args, summary)
            },
        )
        assertTrue(orch.handleUserText("удали").awaitingConfirmation)
        val denied = orch.handleUserText("отмена")
        assertEquals(AgentTurnOutcome.Rejected, denied.outcome)
        assertEquals(task.id, repo.list().single().id)
    }

    private fun assertNotNullGuard(planId: String) {
        assertTrue(TelegramResumeSendGuard.snapshotForPlan(planId).isNotEmpty())
    }

    private fun toolCallResult(id: String, name: String, args: String): LlmResult =
        LlmResult.Success(
            LlmResponse(
                message = ChatMessage(
                    role = "assistant",
                    content = null,
                    toolCalls = listOf(
                        ToolCall(
                            id = id,
                            function = ToolFunctionCall(name = name, arguments = args),
                        ),
                    ),
                ),
            ),
        )

    private class ScriptedLlm(private vararg val results: LlmResult) : LlmProvider {
        override val id: String = "scripted"
        private var index = 0

        override suspend fun complete(request: LlmRequest): LlmResult {
            val result = results.getOrElse(index) { results.last() }
            index += 1
            return result
        }
    }
}
