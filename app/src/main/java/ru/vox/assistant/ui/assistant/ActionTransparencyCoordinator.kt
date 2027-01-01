package ru.vox.assistant.ui.assistant

import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import ru.vox.assistant.data.PlanConsentSnapshot
import ru.vox.assistant.data.PlanLoadHealth
import ru.vox.assistant.data.PlanLookupResult
import ru.vox.assistant.data.PlanMutationResult
import ru.vox.assistant.data.PlanRepository
import ru.vox.assistant.data.PlanTask
import ru.vox.assistant.data.PlanTaskStatus
import ru.vox.core.agent.ActionExecutionTracker
import ru.vox.core.agent.ActionRunSnapshot
import ru.vox.core.agent.ActionRunState
import ru.vox.core.agent.ActionStepBounds
import ru.vox.core.agent.ActionStepSpeechFormatter
import ru.vox.core.agent.AgentTurnOutcome
import ru.vox.core.agent.SensitiveCallPrep
import ru.vox.core.agent.ToolResult
import ru.vox.core.debug.VoxDebugLog
import ru.vox.feature.a11y.ActionAutomationHooks
import ru.vox.feature.a11y.OverlayHighlightState
import ru.vox.feature.a11y.VoxAccessibilityService
import vox.domain.PlanEvent
import vox.domain.PlanExecution
import vox.domain.PlanRun
import vox.domain.PlanStatus
import vox.domain.TaskId
import vox.domain.TaskState

/**
 * Wires [ActionExecutionTracker] to overlay, Plan persistence, and step TTS.
 *
 * Plan contract:
 * - Every new user task is persisted as [PlanTaskStatus.IN_PROGRESS] immediately.
 * - Pause / fail / interruption land as [PlanTaskStatus.PAUSED] so the Plan tab
 *   never loses an abandoned run that can still be resumed.
 * - Explicit overlay Stop lands as [PlanTaskStatus.CANCELLED] (not resumable).
 * - Resume (UI or voice) MUST reuse the existing [PlanTask.id] — never spawn a duplicate.
 *
 * Stop/pause/cancel callbacks keep overlay/mic/TTS/cancel synchronous on the
 * caller thread; durable Plan writes hop to [appScope] (IO) under
 * [NonCancellable], serialized via PlanRepository async APIs. Terminal
 * CANCELLED/PAUSED for a run id suppresses a later in-flight COMPLETED write.
 */
class ActionTransparencyCoordinator(
    private val planRepository: PlanRepository,
    private val speakStep: (String) -> Unit,
    private val cancelAgent: () -> Unit,
    private val localeProvider: () -> ru.vox.core.agent.AgentLocale = {
        ru.vox.core.agent.AgentLocale.RU
    },
    /**
     * Production: [VoxApp.applicationScope] (IO). Tests omit this and get
     * [Dispatchers.Unconfined] so durable writes settle eagerly under runBlocking.
     */
    private val appScope: CoroutineScope =
        CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
) {
    private val locale: ru.vox.core.agent.AgentLocale get() = localeProvider()

    @Volatile
    private var userOverlayStopInFlight: Boolean = false

    /** Survives [tracker.fail] going IDLE so continuation / confirm can re-arm. */
    @Volatile
    private var lastPlanTaskId: String? = null

    @Volatile
    private var pendingUserNotice: String? = null

    /** True after [persistPaused] already ran for the current paused snapshot. */
    @Volatile
    private var pausedPersistAttempted: Boolean = false

    /** Ephemeral run id → committed Plan row after the first successful save. */
    @Volatile
    private var ephemeralBoundId: String? = null

    @Volatile
    private var ephemeralSourceId: String? = null

    private var execution: PlanExecution? = null

    /** Caller holds the coordinator monitor through tracker publication. */
    private fun startExecution(id: String, turn: PlanTurn?) {
        val task = TaskId(id)
        val owner = PlanRun(task, generation.incrementAndGet())
        val state = execution?.takeIf { it.task.id == task && it.task.status.unfinished }
            ?: PlanExecution(TaskState(task, PlanStatus.IN_PROGRESS))
        execution = checkNotNull(state.transition(owner, PlanEvent.START))
        turn?.owner = owner
        pausedPersistAttempted = false
        clearTerminalOverride(id)
        nextWriteEpoch(id)
    }

    private fun advance(event: PlanEvent, owner: PlanRun? = execution?.run): Boolean {
        if (owner == null) return false
        execution = execution?.transition(owner, event) ?: return false
        return true
    }

    private val durableJobsLock = Any()
    private val durableJobs = mutableListOf<Job>()

    /** Monotonic write epoch per Plan row (run id). */
    private val writeEpochByPlanId = ConcurrentHashMap<String, AtomicLong>()

    /**
     * Terminal status claimed by stop/pause for a Plan row; blocks later
     * COMPLETED durable writes for the same run.
     */
    private val terminalOverrideByPlanId = ConcurrentHashMap<String, PlanTaskStatus>()

    /** Outcome of [beginUserTask]. Resume save failure must not start the agent. */
    sealed class BeginUserTaskResult {
        data class Started(
            val planTaskId: String,
            val savedToPlan: Boolean,
            val notice: String? = null,
        ) : BeginUserTaskResult()

        data class ResumeBlocked(val notice: String) : BeginUserTaskResult()

        data object Skipped : BeginUserTaskResult()
    }

    /** True while [cancelFromOverlayStop] owns the cancellation (skip PAUSED persist). */
    fun isUserOverlayStopInFlight(): Boolean = userOverlayStopInFlight
    val tracker = ActionExecutionTracker(
        listener = object : ActionExecutionTracker.Listener {
            override fun onOverlay(snapshot: ActionRunSnapshot) {
                pushOverlay(snapshot)
            }

            override fun onSpeakStep(phrase: String) {
                VoxDebugLog.i("ActionStep", "speak request: $phrase")
                speakStep(phrase)
            }

            override fun onLog(tag: String, message: String) {
                VoxDebugLog.i(tag, message)
            }

            override fun onPaused(snapshot: ActionRunSnapshot) {
                persistPaused(snapshot, reason = "paused")
            }

            override fun onFailed(snapshot: ActionRunSnapshot, reason: String?) {
                persistPaused(snapshot, reason = reason ?: "failed")
            }
        },
    )

    fun installHooks() {
        ActionAutomationHooks.isExecutionRunning = { tracker.isRunning() }
        ActionAutomationHooks.onUserIntervention = { pauseFromUserIntervention() }
        ActionAutomationHooks.onHighlightBounds = { report ->
            if (tracker.isRunning()) {
                val left = report.left
                val top = report.top
                val right = report.right
                val bottom = report.bottom
                val bounds = if (left != null && top != null && right != null && bottom != null) {
                    ActionStepBounds(left, top, right, bottom).takeIf { it.isValid() }
                } else {
                    null
                }
                tracker.updateTarget(
                    bounds = bounds,
                    packageName = report.packageName,
                    label = report.label,
                )
            }
        }
    }

    /** Manual overlay probe from the Test screen. */
    fun probeOverlay(): String {
        val service = VoxAccessibilityService.instance
        if (service == null) {
            VoxDebugLog.i("ActionOverlay", "probe skip — service not active")
            return "Сервис доступности Vox не активен — включите его в настройках."
        }
        val ok = service.probeHighlightOverlay()
        return if (ok) {
            "Показываю подсветку на экране на пару секунд."
        } else {
            "Не удалось показать подсветку — смотрите логи ActionOverlay."
        }
    }

    /**
     * Starts (or resumes) a user task.
     *
     * @param instruction Agent-facing text for this turn (may include resume hints).
     * @param planTaskId When set, reuse that Plan row; tracker instruction stays the clean
     *   task [PlanTask.details] so resume annotations never pollute persistence.
     */
    suspend fun beginUserTask(
        instruction: String,
        planTaskId: String? = null,
    ): BeginUserTaskResult {
        val trimmed = instruction.trim()
        if (trimmed.isEmpty()) return BeginUserTaskResult.Skipped
        pendingUserNotice = null

        val existing = planTaskId?.takeIf { it.isNotBlank() }?.let { planRepository.find(it) }
        val resolvedId: String
        val trackerInstruction: String
        val trackerTitle: String?
        var savedToPlan = true
        var startNotice: String? = null

        if (planTaskId?.isNotBlank() == true && existing == null) {
            val health = planRepository.loadHealth.value
            val notice = if (health is PlanLoadHealth.IoError) {
                "Не удалось сохранить продолжение задачи. Задача не запущена."
            } else {
                "Задача не найдена."
            }
            return BeginUserTaskResult.ResumeBlocked(notice)
        }

        if (existing != null) {
            if (existing.status == PlanTaskStatus.CANCELLED || existing.status == PlanTaskStatus.COMPLETED) {
                return BeginUserTaskResult.ResumeBlocked("Задача уже завершена или отменена.")
            }
            val cleanDetails = stripResumeAnnotations(existing.details).ifBlank { existing.details }
            if (cleanDetails != existing.details) {
                when (
                    val cleaned = planRepository.editAsync(
                        id = existing.id,
                        details = cleanDetails,
                    )
                ) {
                    is PlanMutationResult.PersistFailed -> {
                        VoxDebugLog.e(
                            "Plan",
                            "beginUserTask clean details not saved kind=${cleaned.kind}",
                        )
                    }
                    else -> Unit
                }
            }
            val merged = mergeTelegramGuard(existing)
            when (
                val marked = planRepository.markInProgressAsync(
                    existing.id,
                    unconfirmedTelegramSends = merged,
                )
            ) {
                is PlanMutationResult.Ok -> {
                    TelegramResumeSendGuard.forgetVerifiedForPlan(existing.id)
                }
                is PlanMutationResult.PersistFailed,
                PlanMutationResult.NotFound,
                PlanMutationResult.Stale,
                -> {
                    VoxDebugLog.e("Plan", "beginUserTask resume not saved id=${existing.id}")
                    val notice = "Не удалось сохранить продолжение задачи. Задача не запущена."
                    return BeginUserTaskResult.ResumeBlocked(notice)
                }
            }
            resolvedId = existing.id
            trackerInstruction = cleanDetails
            trackerTitle = existing.title
        } else {
            AssistRuntime.resumeGuardAllowAsk = false
            settlePriorRunBeforeNewTask()
            val matchInProgress = planRepository.list().firstOrNull {
                it.status == PlanTaskStatus.IN_PROGRESS &&
                    it.details.equals(trimmed, ignoreCase = true) &&
                    !isLiveRun(it.id)
            }
            if (matchInProgress != null) {
                val merged = mergeTelegramGuard(matchInProgress)
                when (
                    val marked = planRepository.markInProgressAsync(
                        matchInProgress.id,
                        unconfirmedTelegramSends = merged,
                    )
                ) {
                    is PlanMutationResult.Ok -> {
                        TelegramResumeSendGuard.forgetVerifiedForPlan(matchInProgress.id)
                    }
                    else -> {
                        VoxDebugLog.e(
                            "Plan",
                            "beginUserTask match resume not saved id=${matchInProgress.id}",
                        )
                        return BeginUserTaskResult.ResumeBlocked(
                            "Не удалось сохранить продолжение задачи. Задача не запущена.",
                        )
                    }
                }
                resolvedId = matchInProgress.id
                trackerInstruction = matchInProgress.details
                trackerTitle = matchInProgress.title
            } else {
                when (
                    val added = planRepository.addAsync(
                        title = ActionStepSpeechFormatter.forSpeech(trimmed, 48)
                            .ifBlank { "Задача" },
                        details = trimmed,
                        status = PlanTaskStatus.IN_PROGRESS,
                    )
                ) {
                    is PlanMutationResult.Ok -> {
                        resolvedId = added.value.id
                        trackerInstruction = trimmed
                        trackerTitle = null
                    }
                    is PlanMutationResult.PersistFailed,
                    PlanMutationResult.NotFound,
                    PlanMutationResult.Stale,
                    -> {
                        // New work may still run unsaved, with its own id and guard.
                        resolvedId = "ephemeral-" + UUID.randomUUID().toString()
                        trackerInstruction = trimmed
                        trackerTitle = null
                        savedToPlan = false
                        startNotice = "Задача не сохранена в план."
                        noteUserNotice(startNotice)
                        ephemeralSourceId = resolvedId
                        ephemeralBoundId = null
                        VoxDebugLog.e("Plan", "beginUserTask add not saved; using ephemeral id")
                    }
                }
            }
        }

        val turn = coroutineContext[PlanTurn]
        synchronized(this) {
            val priorId = tracker.snapshot.value.planTaskId
            if (tracker.isActive() && priorId == resolvedId) {
                VoxDebugLog.i(
                    "Plan",
                    "resume same planTaskId=$resolvedId — clear tracker without supersede",
                )
                tracker.clear()
            } else if (existing != null) {
                settlePriorRunBeforeNewTask()
            }

            startExecution(resolvedId, turn)
            lastPlanTaskId = resolvedId
            VoxDebugLog.i("Plan", "beginUserTask planTaskId=$resolvedId saved=$savedToPlan")
            AssistRuntime.toggleFlapGuard.reset()
            tracker.start(
                instruction = trackerInstruction,
                title = trackerTitle,
                planTaskId = resolvedId,
            )
        }
        return BeginUserTaskResult.Started(resolvedId, savedToPlan, startNotice)
    }

    fun consumeUserNotice(): String? {
        val notice = pendingUserNotice
        pendingUserNotice = null
        return notice
    }

    fun isLiveRun(taskId: String): Boolean =
        tracker.isRunning() && tracker.snapshot.value.planTaskId == taskId

    fun canResumeTask(task: PlanTask): Boolean {
        if (isLiveRun(task.id)) return false
        return task.status == PlanTaskStatus.PAUSED ||
            task.status == PlanTaskStatus.PLANNED ||
            task.status == PlanTaskStatus.IN_PROGRESS
    }

    private fun noteUserNotice(text: String) {
        pendingUserNotice = text
    }

    @Synchronized
    private fun settlePriorRunBeforeNewTask() {
        when {
            tracker.isPaused() -> {
                if (!pausedPersistAttempted) {
                    persistPaused(tracker.snapshot.value, reason = "superseded")
                }
                tracker.clear()
            }
            tracker.isRunning() -> {
                // fail() → onFailed → persistPaused once
                tracker.fail("interrupted_by_new_task")
            }
        }
    }

    fun noteToolStep(toolName: String, argsJson: String, spokenOverride: String? = null) {
        if (!tracker.isRunning()) {
            VoxDebugLog.w("ActionStep", "noteToolStep skipped — tracker not RUNNING tool=$toolName")
            return
        }
        runCatching {
            val phrase = spokenOverride?.trim()?.takeIf { it.isNotEmpty() }
                ?: ActionStepSpeechFormatter.fromTool(toolName, argsJson)
            val step = tracker.beginStep(type = toolName, humanDescription = phrase)
            tracker.completeStep(step)
        }.onFailure {
            VoxDebugLog.e("ActionStep", "noteToolStep failed tool=$toolName: ${it.message}")
        }
    }

    @Synchronized
    fun pauseFromUserIntervention() {
        if (!tracker.isRunning()) return
        if (userOverlayStopInFlight) {
            VoxDebugLog.d("ActionStep", "auto-pause skipped — overlay stop in flight")
            return
        }
        VoxDebugLog.i("ActionStep", "auto-pause from user intervention")
        tracker.pause(reason = "user_intervention")
        cancelAgent()
    }

    /**
     * Explicit Stop from the action overlay button.
     * Marks CANCELLED (not PAUSED), hides overlay, then cancels the agent job.
     * Caller ([AgentSessionController.stopByUserOverlayButton]) owns TTS / speak.
     *
     * @return true when a running/paused run was cancelled
     */
    @Synchronized
    fun cancelFromOverlayStop(): Boolean {
        if (!tracker.isRunning() && !tracker.isPaused()) {
            VoxDebugLog.d("ActionStep", "cancelFromOverlayStop noop — idle")
            hideOverlayNow()
            return false
        }
        if (!advance(PlanEvent.STOP)) return false
        userOverlayStopInFlight = true
        return try {
            VoxDebugLog.i("ActionStep", "agent stopped by user (overlay button)")
            val snap = tracker.snapshot.value
            val id = boundPlanId(snap.planTaskId)
            val last = snap.lastCompletedStep?.humanDescription ?: snap.currentStepLabel
            // Immediate UX: cancel tracker + hide overlay on the caller thread.
            tracker.cancel(reason = "overlay_stop")
            hideOverlayNow()
            scheduleCancelledDurable(id, last)
            true
        } finally {
            // Leave the flag true until the agent job's CancellationException settles;
            // cleared by [clearUserOverlayStopFlag] from the session controller.
        }
    }

    private fun scheduleCancelledDurable(id: String?, last: String?) {
        if (id.isNullOrBlank()) return
        if (id.startsWith("ephemeral-")) {
            TelegramResumeSendGuard.clearForPlan(id)
            return
        }
        val priorStatus = planRepository.find(id)?.status
        planRepository.publishOptimisticStatus(
            id = id,
            status = PlanTaskStatus.CANCELLED,
            lastCompletedStep = last,
            clearUnconfirmedTelegramSends = true,
        )
        val epoch = claimTerminal(id, PlanTaskStatus.CANCELLED)
        scheduleDurablePlanWrite(id, epoch) {
            applyMarkCancelledDurable(id, last, priorStatus)
        }
    }

    private suspend fun applyMarkCancelledDurable(
        id: String,
        last: String?,
        priorStatus: PlanTaskStatus?,
    ) {
        when (
            val cancelled = planRepository.markCancelledAsync(
                id = id,
                lastCompletedStep = last,
            )
        ) {
            is PlanMutationResult.Ok -> {
                TelegramResumeSendGuard.clearForPlan(id)
                AssistRuntime.resumeGuardAllowAsk = false
                VoxDebugLog.i("Plan", "markCancelled id=$id reason=overlay_stop")
            }
            is PlanMutationResult.PersistFailed -> {
                if (priorStatus != null) {
                    planRepository.publishOptimisticStatus(
                        id = id,
                        status = priorStatus,
                        lastCompletedStep = last,
                    )
                }
                clearTerminalOverride(id)
                VoxDebugLog.e(
                    "Plan",
                    "markCancelled not saved id=$id kind=${cancelled.kind}",
                )
                noteUserNotice("Остановка не сохранена в плане.")
            }
            PlanMutationResult.NotFound,
            PlanMutationResult.Stale,
            -> VoxDebugLog.e("Plan", "markCancelled not found id=$id")
        }
    }

    fun clearUserOverlayStopFlag() {
        userOverlayStopInFlight = false
    }

    @Synchronized
    fun pauseCurrentTask(cancel: Boolean = true): ToolResult {
        if (!tracker.isRunning() && !tracker.isPaused()) {
            return ToolResult.Err("Сейчас нет выполняемой задачи для паузы.")
        }
        if (tracker.isRunning()) {
            tracker.pause(reason = "voice")
            if (cancel) cancelAgent()
        }
        return ToolResult.Ok(ActionStepSpeechFormatter.paused())
    }

    /**
     * Persist the active run as PAUSED and clear the tracker.
     * Used for CancellationException / explicit cancelActive.
     */
    @Synchronized
    fun interruptActiveRun(reason: String) {
        if (userOverlayStopInFlight) {
            VoxDebugLog.d(
                "ActionStep",
                "interruptActiveRun skipped — overlay stop owns cancel reason=$reason",
            )
            hideOverlayNow()
            return
        }
        if (!tracker.isRunning() && !tracker.isPaused()) {
            VoxDebugLog.d("ActionStep", "interruptActiveRun noop — idle reason=$reason")
            return
        }
        VoxDebugLog.i("ActionStep", "interruptActiveRun reason=$reason")
        val snap = tracker.snapshot.value
        if (tracker.isRunning()) {
            // pause() → onPaused → persistPaused
            tracker.pause(reason = reason)
        } else if (!pausedPersistAttempted) {
            persistPaused(snap, reason = reason)
        }
        hideOverlayNow()
    }

    fun getLastAction(): ToolResult = ToolResult.Ok(tracker.lastActionSummary())

    private suspend fun planReadError(): ToolResult.Err? {
        planRepository.retryLoadAsync()
        return when (planRepository.loadHealth.value) {
            is PlanLoadHealth.IoError, PlanLoadHealth.Unrecoverable ->
                ToolResult.Err("Не удалось прочитать план задач.")
            else -> null
        }
    }

    suspend fun listPlanTasks(): ToolResult =
        planReadError() ?: ToolResult.Ok(planRepository.formatListForTool())

    suspend fun addPlanTask(title: String, details: String, note: String?): ToolResult = when (
        val result = planRepository.addAsync(title = title, details = details, scheduledNote = note)
    ) {
        is PlanMutationResult.Ok ->
            ToolResult.Ok("Добавил задачу в план: ${result.value.title}")
        is PlanMutationResult.PersistFailed ->
            ToolResult.Err("Не удалось сохранить задачу в план.")
        PlanMutationResult.NotFound,
        PlanMutationResult.Stale,
        ->
            ToolResult.Err("Не удалось сохранить задачу в план.")
    }

    suspend fun editPlanTask(
        idOrTitle: String,
        title: String?,
        details: String?,
        note: String?,
    ): ToolResult {
        planReadError()?.let { return it }
        val task = when (val looked = lookupForMutation(idOrTitle)) {
            is PlanLookupResult.Unique -> looked.task
            is PlanLookupResult.Ambiguous -> {
                val clarify = PlanTargetSpeech.fromLookup(looked, locale)!!
                return ToolResult.NeedsClarification(
                    clarify.question,
                    choiceIds = clarify.choiceIds,
                    choiceTitles = clarify.choiceTitles,
                    choiceDetails = clarify.choiceDetails,
                    choiceStatuses = clarify.choiceStatuses,
                )
            }
            PlanLookupResult.NotFound ->
                return ToolResult.Err(PlanTargetSpeech.notFoundMessage(locale))
            is PlanLookupResult.StoreUnreadable ->
                return ToolResult.Err(PlanTargetSpeech.storeUnreadable(locale))
        }
        return when (
            val updated = planRepository.editAsync(
                id = task.id,
                title = title,
                details = details,
                scheduledNote = note,
            )
        ) {
            is PlanMutationResult.Ok ->
                ToolResult.Ok(
                    if (locale == ru.vox.core.agent.AgentLocale.RU) {
                        "Обновил задачу «${updated.value.title}»"
                    } else {
                        "Updated task “${updated.value.title}”"
                    },
                )
            PlanMutationResult.NotFound ->
                ToolResult.Err(PlanTargetSpeech.notFoundMessage(locale))
            PlanMutationResult.Stale ->
                ToolResult.Err(PlanTargetSpeech.staleMessage(locale))
            is PlanMutationResult.PersistFailed ->
                ToolResult.Err(
                    if (locale == ru.vox.core.agent.AgentLocale.RU) {
                        "Не удалось сохранить изменения задачи."
                    } else {
                        "Could not save the task changes."
                    },
                )
        }
    }

    /**
     * Resolves [delete_plan_task] before ConfirmationGuard publishes pending consent.
     */
    suspend fun prepareDeleteConfirmation(
        arguments: String,
        @Suppress("UNUSED_PARAMETER") defaultSummary: String,
    ): SensitiveCallPrep {
        planReadError()?.let { return SensitiveCallPrep.Fail(it.message) }
        val idOrTitle = parseDeleteLabel(arguments)
            ?: return SensitiveCallPrep.Fail(
                if (locale ==
                    ru.vox.core.agent.AgentLocale.RU
                ) {
                    "Нужен id_or_title"
                } else {
                    "Need id_or_title"
                },
            )
        return when (val looked = lookupForMutation(idOrTitle)) {
            is PlanLookupResult.Unique -> {
                val task = looked.task
                val consent = PlanConsentSnapshot.of(task)
                val args = buildJsonObject {
                    put("id", consent.id)
                    put("confirmed_title", consent.title)
                    put("confirmed_details", consent.details)
                }.toString()
                SensitiveCallPrep.Ready(
                    arguments = args,
                    summary = PlanTargetSpeech.deleteSummary(task, locale),
                )
            }
            is PlanLookupResult.Ambiguous -> {
                val clarify = PlanTargetSpeech.fromLookup(looked, locale)!!
                SensitiveCallPrep.Clarify(
                    clarify.question,
                    choiceIds = clarify.choiceIds,
                    choiceTitles = clarify.choiceTitles,
                    choiceDetails = clarify.choiceDetails,
                    choiceStatuses = clarify.choiceStatuses,
                )
            }
            PlanLookupResult.NotFound ->
                SensitiveCallPrep.Fail(PlanTargetSpeech.notFoundMessage(locale))
            is PlanLookupResult.StoreUnreadable ->
                SensitiveCallPrep.Fail(PlanTargetSpeech.storeUnreadable(locale))
        }
    }

    suspend fun deletePlanTask(
        idOrTitle: String,
        confirmedTitle: String? = null,
        confirmedDetails: String? = null,
    ): ToolResult {
        planReadError()?.let { return it }
        if (confirmedTitle != null) {
            val consent = PlanConsentSnapshot(
                id = idOrTitle.trim(),
                title = confirmedTitle,
                details = confirmedDetails.orEmpty(),
            )
            return commitDelete(consent)
        }
        val task = when (val looked = lookupForMutation(idOrTitle)) {
            is PlanLookupResult.Unique -> looked.task
            is PlanLookupResult.Ambiguous -> {
                val clarify = PlanTargetSpeech.fromLookup(looked, locale)!!
                return ToolResult.NeedsClarification(
                    clarify.question,
                    choiceIds = clarify.choiceIds,
                    choiceTitles = clarify.choiceTitles,
                    choiceDetails = clarify.choiceDetails,
                    choiceStatuses = clarify.choiceStatuses,
                )
            }
            PlanLookupResult.NotFound ->
                return ToolResult.Err(PlanTargetSpeech.notFoundMessage(locale))
            is PlanLookupResult.StoreUnreadable ->
                return ToolResult.Err(PlanTargetSpeech.storeUnreadable(locale))
        }
        return commitDelete(PlanConsentSnapshot.of(task))
    }

    private suspend fun commitDelete(consent: PlanConsentSnapshot): ToolResult =
        when (val deleted = planRepository.deleteAsync(consent.id, consent)) {
            is PlanMutationResult.Ok -> {
                cancelRunIfMatches(consent.id)
                TelegramResumeSendGuard.clearForPlan(consent.id)
                ToolResult.Ok(
                    if (locale == ru.vox.core.agent.AgentLocale.RU) {
                        "Удалил задачу: ${consent.title}"
                    } else {
                        "Deleted task: ${consent.title}"
                    },
                )
            }
            PlanMutationResult.NotFound ->
                ToolResult.Err(PlanTargetSpeech.selectAgainNotFound(locale))
            PlanMutationResult.Stale ->
                ToolResult.Err(PlanTargetSpeech.staleMessage(locale))
            is PlanMutationResult.PersistFailed ->
                ToolResult.Err(
                    if (locale == ru.vox.core.agent.AgentLocale.RU) {
                        "Не удалось удалить задачу: изменения не сохранены."
                    } else {
                        "Could not delete the task: changes were not saved."
                    },
                )
        }

    private fun lookupForMutation(query: String): PlanLookupResult {
        val exclude = activePlanTaskId()?.let { setOf(it) }.orEmpty()
        return planRepository.lookup(query, excludeFuzzyIds = exclude)
    }

    /**
     * Deletes a Plan task from UI. [consent] must match the dialog that was shown.
     * Cancels the agent and clears overlay only when that id is the active/paused run.
     */
    suspend fun deletePlanTaskFromUi(
        taskId: String,
        consent: PlanConsentSnapshot? = null,
    ): PlanMutationResult<Unit> {
        val health = planRepository.loadHealth.value
        if (health is PlanLoadHealth.IoError) {
            planRepository.retryLoadAsync()
            if (planRepository.loadHealth.value is PlanLoadHealth.IoError) {
                return PlanMutationResult.PersistFailed(
                    (planRepository.loadHealth.value as PlanLoadHealth.IoError).kind,
                )
            }
        }
        val snapshot = consent ?: planRepository.find(taskId)?.let { PlanConsentSnapshot.of(it) }
            ?: return PlanMutationResult.NotFound
        if (snapshot.id != taskId.trim()) {
            return PlanMutationResult.NotFound
        }
        return when (val deleted = planRepository.deleteAsync(snapshot.id, snapshot)) {
            is PlanMutationResult.Ok -> {
                cancelRunIfMatches(snapshot.id)
                TelegramResumeSendGuard.clearForPlan(snapshot.id)
                deleted
            }
            else -> deleted
        }
    }

    /** UI path: uses suspend Plan I/O (no blockingIo on the caller). */
    suspend fun deletePlanTaskFromUiAsync(
        taskId: String,
        consent: PlanConsentSnapshot? = null,
    ): PlanMutationResult<Unit> {
        val health = planRepository.loadHealth.value
        if (health is PlanLoadHealth.IoError) {
            planRepository.retryLoadAsync()
            if (planRepository.loadHealth.value is PlanLoadHealth.IoError) {
                return PlanMutationResult.PersistFailed(
                    (planRepository.loadHealth.value as PlanLoadHealth.IoError).kind,
                )
            }
        }
        val snapshot = consent
            ?: planRepository.list().firstOrNull { it.id == taskId.trim() }
                ?.let { PlanConsentSnapshot.of(it) }
            ?: return PlanMutationResult.NotFound
        if (snapshot.id != taskId.trim()) {
            return PlanMutationResult.NotFound
        }
        return when (val deleted = planRepository.deleteAsync(snapshot.id, snapshot)) {
            is PlanMutationResult.Ok -> {
                cancelRunIfMatches(snapshot.id)
                TelegramResumeSendGuard.clearForPlan(snapshot.id)
                deleted
            }
            else -> deleted
        }
    }

    private fun mergeTelegramGuard(
        task: PlanTask,
    ): List<ru.vox.assistant.data.UnconfirmedTelegramSend> {
        val merged = TelegramResumeSendGuard.mergeWithPlan(task.id, task.unconfirmedTelegramSends)
        AssistRuntime.resumeGuardAllowAsk = merged.isNotEmpty()
        return merged
    }

    private fun restoreTelegramGuard(task: PlanTask) {
        mergeTelegramGuard(task)
    }

    private fun boundPlanId(planId: String?): String? {
        if (planId.isNullOrBlank()) return planId
        if (planId.startsWith("ephemeral-") &&
            ephemeralSourceId == planId &&
            !ephemeralBoundId.isNullOrBlank()
        ) {
            return ephemeralBoundId
        }
        return planId
    }

    /** Active Plan row id for tying unconfirmed Telegram sends. */
    fun activePlanTaskId(): String? =
        boundPlanId(tracker.snapshot.value.planTaskId ?: lastPlanTaskId)

    /**
     * Persist current [TelegramResumeSendGuard] entries for the active Plan row
     * only (no message text in logs). Called after unconfirmed / verified send paths.
     */
    suspend fun persistUnconfirmedTelegramSends() {
        val id = activePlanTaskId() ?: return
        val snap = TelegramResumeSendGuard.snapshotForPlan(id)
        when (val saved = planRepository.setUnconfirmedTelegramSendsAsync(id, snap)) {
            is PlanMutationResult.Ok -> {
                VoxDebugLog.i(
                    "Plan",
                    "persist unconfirmedTelegramSends count=${snap.size} id=$id",
                )
            }
            is PlanMutationResult.PersistFailed -> {
                // In-memory resend guard stays active.
                VoxDebugLog.e(
                    "Plan",
                    "unconfirmedTelegramSends not saved id=$id kind=${saved.kind} count=${snap.size}",
                )
            }
            PlanMutationResult.NotFound,
            PlanMutationResult.Stale,
            -> {
                VoxDebugLog.e("Plan", "unconfirmedTelegramSends not found id=$id")
            }
        }
    }

    /**
     * Marks task IN_PROGRESS, starts tracker, returns LLM-facing instruction
     * so the current ReAct loop can continue the work.
     */
    suspend fun resumePlanTask(idOrTitle: String?): ToolResult {
        planReadError()?.let { return it }
        val task = when {
            idOrTitle.isNullOrBlank() -> resolveLatestResumable()
                ?: return ToolResult.Err("Нет запаузенных задач для продолжения.")
            else -> when (val looked = lookupForMutation(idOrTitle)) {
                is PlanLookupResult.Unique -> {
                    if (!canResumeTask(looked.task)) {
                        return ToolResult.Err(PlanTargetSpeech.notFoundMessage(locale))
                    }
                    looked.task
                }
                is PlanLookupResult.Ambiguous -> {
                    val resumable = looked.candidates.filter { canResumeTask(it) }
                    when {
                        resumable.isEmpty() ->
                            return ToolResult.Err(PlanTargetSpeech.notFoundMessage(locale))
                        resumable.size == 1 -> resumable[0]
                        else -> {
                            val clarify = PlanTargetSpeech.fromLookup(
                                PlanLookupResult.Ambiguous(resumable),
                                locale,
                            )!!
                            return ToolResult.NeedsClarification(
                                clarify.question,
                                choiceIds = clarify.choiceIds,
                                choiceTitles = clarify.choiceTitles,
                                choiceDetails = clarify.choiceDetails,
                                choiceStatuses = clarify.choiceStatuses,
                            )
                        }
                    }
                }
                PlanLookupResult.NotFound ->
                    return ToolResult.Err(PlanTargetSpeech.notFoundMessage(locale))
                is PlanLookupResult.StoreUnreadable ->
                    return ToolResult.Err(PlanTargetSpeech.storeUnreadable(locale))
            }
        }
        val clean = ensureCleanDetails(task)
        if (clean.details != task.details) {
            when (
                val cleaned = planRepository.editAsync(id = clean.id, details = clean.details)
            ) {
                is PlanMutationResult.PersistFailed -> {
                    VoxDebugLog.e(
                        "Plan",
                        "resumePlanTask clean details not saved kind=${cleaned.kind}",
                    )
                }
                else -> Unit
            }
        }
        val merged = mergeTelegramGuard(clean)
        when (
            val marked = planRepository.markInProgressAsync(
                clean.id,
                unconfirmedTelegramSends = merged,
            )
        ) {
            is PlanMutationResult.Ok -> {
                TelegramResumeSendGuard.forgetVerifiedForPlan(clean.id)
            }
            PlanMutationResult.NotFound,
            PlanMutationResult.Stale,
            ->
                return ToolResult.Err(PlanTargetSpeech.notFoundMessage(locale))
            is PlanMutationResult.PersistFailed ->
                return ToolResult.Err("Не удалось сохранить продолжение задачи.")
        }
        val turn = coroutineContext[PlanTurn]
        synchronized(this) {
            if (tracker.isPaused() && tracker.snapshot.value.planTaskId == clean.id) {
                startExecution(clean.id, turn)
                tracker.resume()
            } else {
                if (tracker.isActive() && tracker.snapshot.value.planTaskId != clean.id) {
                    persistPaused(tracker.snapshot.value, reason = "superseded_by_resume")
                    tracker.clear()
                } else if (tracker.isActive() && tracker.snapshot.value.planTaskId == clean.id) {
                    tracker.clear()
                }
                startExecution(clean.id, turn)
                tracker.start(
                    instruction = clean.details,
                    title = clean.title,
                    planTaskId = clean.id,
                )
            }
            lastPlanTaskId = clean.id
        }
        return ToolResult.Ok(buildResumeMessage(clean))
    }

    fun buildResumeInstruction(task: PlanTask): String {
        val cleanDetails = stripResumeAnnotations(task.details).ifBlank { task.details.trim() }
        return buildString {
            append(cleanDetails)
            val last = task.lastCompletedStep
            if (!last.isNullOrBlank()) {
                append("\nУже сделано ранее: ")
                append(last.trim())
                append(". Продолжи со следующего шага, не повторяя завершённое.")
            }
        }
    }

    /**
     * Prepares a UI resume: returns agent text + [planTaskId] for [AgentSessionController.submit].
     * Does not start the tracker itself — [beginUserTask] with [UiResume.planTaskId] owns that.
     */
    fun prepareUiResume(task: PlanTask): UiResume {
        val clean = ensureCleanDetails(task)
        VoxDebugLog.i("Plan", "prepareUiResume id=${clean.id} status=${clean.status}")
        return UiResume(
            planTaskId = clean.id,
            agentText = buildResumeInstruction(clean),
        )
    }

    data class UiResume(val planTaskId: String, val agentText: String)

    /**
     * Re-arms the same Plan row after exhaustion / pause so a later
     * [onAgentTurnFinished] can apply [AgentTurnOutcome.Completed].
     * No duplicate Plan entry.
     */
    fun currentRunInstruction(): String? =
        tracker.snapshot.value.instruction?.takeIf { it.isNotBlank() }
            ?: lastPlanTaskId?.let { planRepository.find(it)?.details }

    suspend fun rearmCurrentRun(): BeginUserTaskResult {
        val turn = coroutineContext[PlanTurn]
        val snapId = tracker.snapshot.value.planTaskId
        val id = listOf(snapId, lastPlanTaskId).firstOrNull {
            !it.isNullOrBlank() && !it.startsWith("ephemeral-")
        } ?: snapId ?: lastPlanTaskId
            ?: return BeginUserTaskResult.Skipped
        if (id.startsWith("ephemeral-")) {
            if (tracker.isRunning() && tracker.snapshot.value.planTaskId == id) {
                synchronized(this) { startExecution(id, turn) }
                return BeginUserTaskResult.Started(id, savedToPlan = false)
            }
            val bound = boundPlanId(id)
            if (!bound.isNullOrBlank() && bound != id) {
                val task =
                    planRepository.find(bound)
                        ?: return BeginUserTaskResult.ResumeBlocked("Задача недоступна.")
                return beginUserTask(task.details, planTaskId = bound)
            }
            val instruction = tracker.snapshot.value.instruction
                ?: return BeginUserTaskResult.Skipped
            // Still unsaved: restart the same ephemeral run, do not add a row.
            synchronized(this) {
                startExecution(id, turn)
                tracker.start(
                    instruction = instruction,
                    title = tracker.snapshot.value.title,
                    planTaskId = id,
                )
            }
            lastPlanTaskId = id
            return BeginUserTaskResult.Started(id, savedToPlan = false)
        }
        val task =
            planRepository.find(id)
                ?: return BeginUserTaskResult.ResumeBlocked("Задача недоступна.")
        if (task.status == PlanTaskStatus.COMPLETED ||
            task.status == PlanTaskStatus.CANCELLED
        ) {
            return BeginUserTaskResult.Skipped
        }
        if (tracker.isRunning() && tracker.snapshot.value.planTaskId == id) {
            synchronized(this) { startExecution(id, turn) }
            return BeginUserTaskResult.Started(id, savedToPlan = true)
        }
        return beginUserTask(task.details, planTaskId = id)
    }

    fun hasUnconfirmedTelegramSend(): Boolean =
        activePlanTaskId()?.let { TelegramResumeSendGuard.snapshotForPlan(it).isNotEmpty() } == true

    internal suspend fun interruptTurn(reason: String) {
        val turn = coroutineContext[PlanTurn]
        synchronized(this) {
            if (turn != null && turn.owner == execution?.run && turn.owner != null) {
                interruptActiveRun(reason)
            }
        }
    }

    suspend fun onAgentTurnFinished(outcome: AgentTurnOutcome) {
        val turn = coroutineContext[PlanTurn]
        synchronized(this) {
            val owner = if (turn == null) execution?.run else turn.owner
            if (owner != null) finishTurn(outcome, owner)
        }
    }

    private fun finishTurn(outcome: AgentTurnOutcome, owner: PlanRun) {
        val id = boundPlanId(tracker.snapshot.value.planTaskId)
        val effective = if (outcome == AgentTurnOutcome.Completed && hasUnconfirmedTelegramSend()) {
            AgentTurnOutcome.Failed
        } else {
            outcome
        }
        val event = when (effective) {
            AgentTurnOutcome.Completed -> PlanEvent.VERIFIED
            AgentTurnOutcome.NeedsInput -> PlanEvent.ASK
            else -> PlanEvent.INTERRUPT
        }
        if (!advance(event, owner)) return
        when (effective) {
            AgentTurnOutcome.Completed -> {
                if (tracker.isRunning()) {
                    tracker.complete()
                    if (!id.isNullOrBlank()) {
                        if (id.startsWith("ephemeral-")) {
                            // Start already queued the single unsaved notice.
                        } else if (shouldSuppressCompletedWrite(id)) {
                            VoxDebugLog.i(
                                "Plan",
                                "markCompleted suppressed — terminal override id=$id " +
                                    "status=${terminalOverrideByPlanId[id]}",
                            )
                        } else {
                            val epoch = nextWriteEpoch(id)
                            scheduleDurablePlanWrite(id, epoch) {
                                if (shouldSuppressCompletedWrite(id)) {
                                    VoxDebugLog.i(
                                        "Plan",
                                        "markCompleted skipped after stop/pause id=$id",
                                    )
                                    return@scheduleDurablePlanWrite
                                }
                                when (val completed = planRepository.markCompletedAsync(id)) {
                                    is PlanMutationResult.Ok -> {
                                        TelegramResumeSendGuard.clearForPlan(id)
                                        AssistRuntime.resumeGuardAllowAsk = false
                                        VoxDebugLog.i("Plan", "markCompleted id=$id")
                                    }
                                    is PlanMutationResult.PersistFailed -> {
                                        VoxDebugLog.e(
                                            "Plan",
                                            "markCompleted not saved id=$id kind=${completed.kind}",
                                        )
                                        noteUserNotice(
                                            "Действие выполнено, но отметку в плане сохранить не удалось.",
                                        )
                                    }
                                    PlanMutationResult.NotFound,
                                    PlanMutationResult.Stale,
                                    -> {
                                        VoxDebugLog.e("Plan", "markCompleted not found id=$id")
                                        noteUserNotice("Задача не найдена.")
                                    }
                                }
                            }
                        }
                    }
                    hideOverlayNow()
                }
            }
            AgentTurnOutcome.NeedsInput -> {
                // Confirmation / clarification — leave Plan IN_PROGRESS; overlay stays.
                VoxDebugLog.i("Plan", "turn needs input — leave running id=$id")
            }
            AgentTurnOutcome.Rejected,
            AgentTurnOutcome.Failed,
            AgentTurnOutcome.Stalled,
            AgentTurnOutcome.Exhausted,
            -> {
                when {
                    tracker.isRunning() -> {
                        // fail() → onFailed → persistPaused (recoverable)
                        tracker.fail(effective.javaClass.simpleName.lowercase())
                        hideOverlayNow()
                    }
                    tracker.isPaused() -> {
                        if (!pausedPersistAttempted) {
                            persistPaused(
                                tracker.snapshot.value,
                                reason = effective.javaClass.simpleName.lowercase() +
                                    "_while_paused",
                            )
                        }
                        hideOverlayNow()
                    }
                }
            }
        }
    }

    private fun resolveLatestResumable(): PlanTask? {
        val task = planRepository.latestPaused()
            ?: planRepository.list()
                .filter { it.status == PlanTaskStatus.IN_PROGRESS && !isLiveRun(it.id) }
                .maxByOrNull { it.updatedAt }
            ?: return null
        return if (canResumeTask(task)) task else null
    }

    private fun buildResumeMessage(task: PlanTask): String = buildString {
        append("Продолжаю задачу «${task.title}». ")
        append("Инструкция: ${stripResumeAnnotations(task.details).ifBlank { task.details }}. ")
        val last = task.lastCompletedStep
        if (!last.isNullOrBlank()) {
            append("Уже сделано: $last. Продолжи со следующего шага инструментами, ")
            append("не повторяя завершённое.")
        } else {
            append("Выполни задачу инструментами.")
        }
    }

    @Synchronized
    private fun persistPaused(snapshot: ActionRunSnapshot, reason: String) {
        if (snapshot.planTaskId != execution?.run?.task?.value) return
        if (execution?.task?.status != PlanStatus.PAUSED && !advance(PlanEvent.INTERRUPT)) return
        val instruction = snapshot.instruction
        if (instruction.isNullOrBlank()) {
            VoxDebugLog.w("Plan", "persistPaused skipped — empty instruction reason=$reason")
            return
        }
        val cleanInstruction = stripResumeAnnotations(instruction).ifBlank { instruction }
        hideOverlayNow()
        pausedPersistAttempted = true
        val rawId = snapshot.planTaskId
        val planId = boundPlanId(rawId)
        val last = snapshot.lastCompletedStep?.humanDescription ?: snapshot.currentStepLabel
        val sends = listOfNotNull(rawId, planId).distinct()
            .flatMap { TelegramResumeSendGuard.snapshotForPlan(it) }
            .distinctBy { it.chatNorm to it.textNorm }
        val req = PausedPersistRequest(
            snapshot = snapshot,
            planId = planId,
            cleanInstruction = cleanInstruction,
            last = last,
            sends = sends,
            reason = reason,
        )
        if (planId != null && planId.startsWith("ephemeral-")) {
            scheduleEphemeralPausedDurable(req)
            return
        }
        scheduleKnownPausedDurable(req)
        hideOverlayNow()
    }

    private data class PausedPersistRequest(
        val snapshot: ActionRunSnapshot,
        val planId: String?,
        val cleanInstruction: String,
        val last: String?,
        val sends: List<ru.vox.assistant.data.UnconfirmedTelegramSend>,
        val reason: String,
    )

    private fun scheduleEphemeralPausedDurable(req: PausedPersistRequest) {
        val planId = req.planId ?: return
        val epoch = claimTerminal(planId, PlanTaskStatus.PAUSED)
        scheduleDurablePlanWrite(planId, epoch) {
            when (
                val added = planRepository.addAsync(
                    title = req.snapshot.title ?: req.cleanInstruction.take(48),
                    details = req.cleanInstruction,
                    status = PlanTaskStatus.PAUSED,
                    lastCompletedStep = req.last,
                    unconfirmedTelegramSends = req.sends,
                )
            ) {
                is PlanMutationResult.Ok -> {
                    lastPlanTaskId = added.value.id
                    ephemeralSourceId = planId
                    ephemeralBoundId = added.value.id
                    if (req.sends.isNotEmpty()) {
                        TelegramResumeSendGuard.mergeWithPlan(added.value.id, req.sends)
                        TelegramResumeSendGuard.clearForPlan(planId)
                    }
                }
                else -> noteUserNotice("Не удалось сохранить паузу в плане.")
            }
        }
    }

    private fun scheduleKnownPausedDurable(req: PausedPersistRequest) {
        val planId = req.planId
        val epochKey = planId ?: "pause-${UUID.randomUUID()}"
        val priorStatus = planId?.let { planRepository.find(it)?.status }
        if (!planId.isNullOrBlank()) {
            planRepository.publishOptimisticStatus(
                id = planId,
                status = PlanTaskStatus.PAUSED,
                lastCompletedStep = req.last,
            )
        }
        val epoch = claimTerminal(epochKey, PlanTaskStatus.PAUSED)
        scheduleDurablePlanWrite(epochKey, epoch) {
            applySavePausedDurable(req, priorStatus)
        }
    }

    private suspend fun applySavePausedDurable(
        req: PausedPersistRequest,
        priorStatus: PlanTaskStatus?,
    ) {
        val planId = req.planId
        // CANCELLED from overlay Stop wins over a later pause persist.
        if (terminalOverrideByPlanId[planId] == PlanTaskStatus.CANCELLED) {
            VoxDebugLog.i("Plan", "persistPaused skipped — CANCELLED wins id=$planId")
            return
        }
        when (
            val saved = planRepository.savePausedFromRunAsync(
                instruction = req.cleanInstruction,
                title = req.snapshot.title,
                lastCompletedStep = req.last,
                existingTaskId = planId,
                unconfirmedTelegramSends = req.sends.takeIf { it.isNotEmpty() },
            )
        ) {
            is PlanMutationResult.Ok -> {
                VoxDebugLog.i(
                    "Plan",
                    "paused task id=${saved.value.id} reason=${req.reason} " +
                        "unconfirmedSends=${req.sends.size}",
                )
            }
            is PlanMutationResult.PersistFailed -> {
                if (!planId.isNullOrBlank() && priorStatus != null) {
                    planRepository.publishOptimisticStatus(
                        id = planId,
                        status = priorStatus,
                        lastCompletedStep = req.last,
                    )
                    clearTerminalOverride(planId)
                }
                VoxDebugLog.e(
                    "Plan",
                    "persistPaused not saved reason=${req.reason} kind=${saved.kind}",
                )
                noteUserNotice("Не удалось сохранить паузу в плане.")
            }
            PlanMutationResult.NotFound,
            PlanMutationResult.Stale,
            -> {
                VoxDebugLog.e("Plan", "persistPaused not found reason=${req.reason}")
                noteUserNotice("Задача не найдена.")
            }
        }
    }

    @Synchronized
    private fun cancelRunIfMatches(taskId: String) {
        val snap = tracker.snapshot.value
        if (snap.planTaskId == taskId && tracker.isActive()) {
            VoxDebugLog.i("Plan", "delete cancels active run id=$taskId")
            execution = null
            // Clear without persisting PAUSED — the row is about to be removed.
            tracker.clear()
            cancelAgent()
            hideOverlayNow()
        }
    }

    private fun ensureCleanDetails(task: PlanTask): PlanTask {
        val clean = stripResumeAnnotations(task.details)
        if (clean == task.details || clean.isBlank()) return task
        // Memory-only cleanup for sync UI resume prep; durable edit happens on resume mark.
        return task.copy(details = clean)
    }

    private fun nextWriteEpoch(planId: String): Long =
        writeEpochByPlanId.getOrPut(planId) { AtomicLong(0) }.incrementAndGet()

    private fun claimTerminal(planId: String, status: PlanTaskStatus): Long {
        terminalOverrideByPlanId.compute(planId) { _, existing ->
            when {
                existing == PlanTaskStatus.CANCELLED -> existing
                status == PlanTaskStatus.CANCELLED -> status
                else -> status
            }
        }
        return nextWriteEpoch(planId)
    }

    private fun shouldSuppressCompletedWrite(planId: String): Boolean {
        val terminal = terminalOverrideByPlanId[planId] ?: return false
        return terminal == PlanTaskStatus.CANCELLED || terminal == PlanTaskStatus.PAUSED
    }

    private fun clearTerminalOverride(planId: String?) {
        if (planId.isNullOrBlank()) return
        terminalOverrideByPlanId.remove(planId)
    }

    /**
     * Durable Plan mutation on [appScope] / IO. [NonCancellable] so Activity
     * teardown cannot abort the commit after Stop already updated UX.
     */
    private fun scheduleDurablePlanWrite(planId: String, epoch: Long, block: suspend () -> Unit) {
        val job = planRepository.persistFromCallback(appScope) {
            withContext(NonCancellable) {
                val latest = writeEpochByPlanId[planId]?.get() ?: epoch
                if (epoch != latest) {
                    VoxDebugLog.d(
                        "Plan",
                        "durable write skipped stale epoch=$epoch latest=$latest id=$planId",
                    )
                    return@withContext
                }
                block()
            }
        }
        synchronized(durableJobsLock) {
            durableJobs.removeAll { !it.isActive }
            durableJobs.add(job)
        }
    }

    /** Test helper: wait for scheduled durable Plan writes. */
    suspend fun awaitDurablePlanWritesForTest() {
        val jobs = synchronized(durableJobsLock) { durableJobs.toList() }
        jobs.forEach { it.join() }
    }

    private fun parseDeleteLabel(arguments: String): String? {
        val root = runCatching {
            Json.parseToJsonElement(arguments) as? JsonObject
        }.getOrNull() ?: return null
        fun str(key: String): String? =
            (root[key] as? JsonPrimitive)?.content?.trim()?.takeIf { it.isNotEmpty() }
        return str("id")
            ?: str("id_or_title")
            ?: str("title")
            ?: str("query")
    }

    private fun pushOverlay(snapshot: ActionRunSnapshot) {
        // Overlay only while RUNNING — PAUSED / COMPLETED / FAILED / IDLE must detach.
        val visible = snapshot.state == ActionRunState.RUNNING
        val bounds = snapshot.targetBounds
        val state = OverlayHighlightState(
            visible = visible,
            paused = false,
            label = snapshot.currentStepLabel,
            left = bounds?.left,
            top = bounds?.top,
            right = bounds?.right,
            bottom = bounds?.bottom,
        )
        val service = VoxAccessibilityService.instance
        if (service == null) {
            if (visible) {
                VoxDebugLog.i(
                    "ActionOverlay",
                    "skip — service not active state=${snapshot.state} label=${snapshot.currentStepLabel}",
                )
            }
            return
        }
        VoxDebugLog.i(
            "ActionOverlay",
            "render request visible=$visible paused=false state=${snapshot.state} label=${state.label}",
        )
        if (visible) {
            service.updateHighlight(state)
        } else {
            service.hideHighlightImmediate()
        }
    }

    private fun hideOverlayNow() {
        val service = VoxAccessibilityService.instance ?: return
        VoxDebugLog.i("ActionOverlay", "hide immediate (pause/cancel/delete)")
        service.hideHighlightImmediate()
    }

    companion object {
        private val generation = AtomicLong()
        private const val RESUME_MARKER = "Уже сделано ранее"

        /** Removes nested resume hints so details stay the original user instruction. */
        fun stripResumeAnnotations(details: String): String {
            val text = details.trim()
            val idx = text.indexOf(RESUME_MARKER, ignoreCase = true)
            return if (idx < 0) text else text.substring(0, idx).trim()
        }
    }
}
