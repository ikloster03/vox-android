package ru.vox.assistant.ui.assistant

import java.util.UUID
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

/**
 * Wires [ActionExecutionTracker] to overlay, Plan persistence, and step TTS.
 *
 * Plan contract:
 * - Every new user task is persisted as [PlanTaskStatus.IN_PROGRESS] immediately.
 * - Pause / fail / interruption land as [PlanTaskStatus.PAUSED] so the Plan tab
 *   never loses an abandoned run that can still be resumed.
 * - Explicit overlay Stop lands as [PlanTaskStatus.CANCELLED] (not resumable).
 * - Resume (UI or voice) MUST reuse the existing [PlanTask.id] — never spawn a duplicate.
 */
class ActionTransparencyCoordinator(
    private val planRepository: PlanRepository,
    private val speakStep: (String) -> Unit,
    private val cancelAgent: () -> Unit,
    private val localeProvider: () -> ru.vox.core.agent.AgentLocale = {
        ru.vox.core.agent.AgentLocale.RU
    },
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
    fun beginUserTask(instruction: String, planTaskId: String? = null): BeginUserTaskResult {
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
            val cleanDetails = stripResumeAnnotations(existing.details).ifBlank { existing.details }
            if (cleanDetails != existing.details) {
                when (val cleaned = planRepository.edit(id = existing.id, details = cleanDetails)) {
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
                val marked = planRepository.markInProgress(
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
                    val marked = planRepository.markInProgress(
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
                    val added = planRepository.add(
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

        lastPlanTaskId = resolvedId
        pausedPersistAttempted = false
        VoxDebugLog.i("Plan", "beginUserTask planTaskId=$resolvedId saved=$savedToPlan")
        AssistRuntime.toggleFlapGuard.reset()
        tracker.start(
            instruction = trackerInstruction,
            title = trackerTitle,
            planTaskId = resolvedId,
        )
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
    fun cancelFromOverlayStop(): Boolean {
        if (!tracker.isRunning() && !tracker.isPaused()) {
            VoxDebugLog.d("ActionStep", "cancelFromOverlayStop noop — idle")
            hideOverlayNow()
            return false
        }
        userOverlayStopInFlight = true
        return try {
            VoxDebugLog.i("ActionStep", "agent stopped by user (overlay button)")
            val snap = tracker.snapshot.value
            val id = boundPlanId(snap.planTaskId)
            val last = snap.lastCompletedStep?.humanDescription ?: snap.currentStepLabel
            tracker.cancel(reason = "overlay_stop")
            hideOverlayNow()
            if (!id.isNullOrBlank() && !id.startsWith("ephemeral-")) {
                planRepository.persistFromCallback {
                    when (
                        val cancelled = planRepository.markCancelled(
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
                            VoxDebugLog.e(
                                "Plan",
                                "markCancelled not saved id=$id kind=${cancelled.kind}",
                            )
                            noteUserNotice("Остановка не сохранена в плане.")
                        }
                        PlanMutationResult.NotFound,
                        PlanMutationResult.Stale,
                        -> {
                            VoxDebugLog.e("Plan", "markCancelled not found id=$id")
                        }
                    }
                }
            } else if (!id.isNullOrBlank()) {
                TelegramResumeSendGuard.clearForPlan(id)
            }
            true
        } finally {
            // Leave the flag true until the agent job's CancellationException settles;
            // cleared by [clearUserOverlayStopFlag] from the session controller.
        }
    }

    fun clearUserOverlayStopFlag() {
        userOverlayStopInFlight = false
    }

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

    private fun planReadError(): ToolResult.Err? {
        planRepository.retryLoadIfIoError()
        return when (planRepository.loadHealth.value) {
            is PlanLoadHealth.IoError, PlanLoadHealth.Unrecoverable ->
                ToolResult.Err("Не удалось прочитать план задач.")
            else -> null
        }
    }

    fun listPlanTasks(): ToolResult =
        planReadError() ?: ToolResult.Ok(planRepository.formatListForTool())

    fun addPlanTask(title: String, details: String, note: String?): ToolResult = when (
        val result = planRepository.add(title = title, details = details, scheduledNote = note)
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

    fun editPlanTask(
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
            val updated = planRepository.edit(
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
    fun prepareDeleteConfirmation(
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

    fun deletePlanTask(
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

    private fun commitDelete(consent: PlanConsentSnapshot): ToolResult =
        when (val deleted = planRepository.delete(consent.id, consent)) {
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
    fun deletePlanTaskFromUi(
        taskId: String,
        consent: PlanConsentSnapshot? = null,
    ): PlanMutationResult<Unit> {
        val health = planRepository.loadHealth.value
        if (health is PlanLoadHealth.IoError) {
            planRepository.retryLoadIfIoError()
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
        return when (val deleted = planRepository.delete(snapshot.id, snapshot)) {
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
    fun persistUnconfirmedTelegramSends() {
        val id = activePlanTaskId() ?: return
        val snap = TelegramResumeSendGuard.snapshotForPlan(id)
        when (val saved = planRepository.setUnconfirmedTelegramSends(id, snap)) {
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
    fun resumePlanTask(idOrTitle: String?): ToolResult {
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
        val merged = mergeTelegramGuard(clean)
        when (
            val marked = planRepository.markInProgress(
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
        if (tracker.isPaused() && tracker.snapshot.value.planTaskId == clean.id) {
            tracker.resume()
        } else {
            if (tracker.isActive() && tracker.snapshot.value.planTaskId != clean.id) {
                persistPaused(tracker.snapshot.value, reason = "superseded_by_resume")
                tracker.clear()
            } else if (tracker.isActive() && tracker.snapshot.value.planTaskId == clean.id) {
                tracker.clear()
            }
            tracker.start(
                instruction = clean.details,
                title = clean.title,
                planTaskId = clean.id,
            )
        }
        lastPlanTaskId = clean.id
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
        // beginUserTask normalizes the persisted row on the agent worker.
        val clean = task.copy(
            details = stripResumeAnnotations(task.details).ifBlank {
                task.details
            },
        )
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

    fun rearmCurrentRun(): BeginUserTaskResult {
        val snapId = tracker.snapshot.value.planTaskId
        val id = listOf(snapId, lastPlanTaskId).firstOrNull {
            !it.isNullOrBlank() && !it.startsWith("ephemeral-")
        } ?: snapId ?: lastPlanTaskId
            ?: return BeginUserTaskResult.Skipped
        if (id.startsWith("ephemeral-")) {
            if (tracker.isRunning() && tracker.snapshot.value.planTaskId == id) {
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
            tracker.start(
                instruction = instruction,
                title = tracker.snapshot.value.title,
                planTaskId = id,
            )
            lastPlanTaskId = id
            pausedPersistAttempted = false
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
            return BeginUserTaskResult.Started(id, savedToPlan = true)
        }
        return beginUserTask(task.details, planTaskId = id)
    }

    fun hasUnconfirmedTelegramSend(): Boolean =
        activePlanTaskId()?.let { TelegramResumeSendGuard.snapshotForPlan(it).isNotEmpty() } == true

    fun onAgentTurnFinished(outcome: AgentTurnOutcome) {
        val id = boundPlanId(tracker.snapshot.value.planTaskId)
        val effective = if (outcome == AgentTurnOutcome.Completed && hasUnconfirmedTelegramSend()) {
            AgentTurnOutcome.Failed
        } else {
            outcome
        }
        when (effective) {
            AgentTurnOutcome.Completed -> {
                if (tracker.isRunning()) {
                    tracker.complete()
                    if (!id.isNullOrBlank()) {
                        if (id.startsWith("ephemeral-")) {
                            // Start already queued the single unsaved notice.
                        } else {
                            when (val completed = planRepository.markCompleted(id)) {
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

    private fun persistPaused(snapshot: ActionRunSnapshot, reason: String) {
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
        val sends = listOfNotNull(rawId, planId).distinct()
            .flatMap { TelegramResumeSendGuard.snapshotForPlan(it) }
            .distinctBy { it.chatNorm to it.textNorm }
        planRepository.persistFromCallback {
            if (planId != null && planId.startsWith("ephemeral-")) {
                when (
                    val added = planRepository.add(
                        title = snapshot.title ?: cleanInstruction.take(48),
                        details = cleanInstruction,
                        status = PlanTaskStatus.PAUSED,
                        lastCompletedStep = snapshot.lastCompletedStep?.humanDescription
                            ?: snapshot.currentStepLabel,
                        unconfirmedTelegramSends = sends,
                    )
                ) {
                    is PlanMutationResult.Ok -> {
                        lastPlanTaskId = added.value.id
                        ephemeralSourceId = planId
                        ephemeralBoundId = added.value.id
                        if (sends.isNotEmpty()) {
                            TelegramResumeSendGuard.mergeWithPlan(added.value.id, sends)
                            TelegramResumeSendGuard.clearForPlan(planId)
                        }
                    }
                    else -> noteUserNotice("Не удалось сохранить паузу в плане.")
                }
                return@persistFromCallback
            }
            when (
                val saved = planRepository.savePausedFromRun(
                    instruction = cleanInstruction,
                    title = snapshot.title,
                    lastCompletedStep = snapshot.lastCompletedStep?.humanDescription
                        ?: snapshot.currentStepLabel,
                    existingTaskId = planId,
                    unconfirmedTelegramSends = sends.takeIf { it.isNotEmpty() },
                )
            ) {
                is PlanMutationResult.Ok -> {
                    VoxDebugLog.i(
                        "Plan",
                        "paused task id=${saved.value.id} reason=$reason " +
                            "unconfirmedSends=${sends.size}",
                    )
                }
                is PlanMutationResult.PersistFailed -> {
                    VoxDebugLog.e(
                        "Plan",
                        "persistPaused not saved reason=$reason kind=${saved.kind}",
                    )
                    noteUserNotice("Не удалось сохранить паузу в плане.")
                }
                PlanMutationResult.NotFound,
                PlanMutationResult.Stale,
                -> {
                    VoxDebugLog.e("Plan", "persistPaused not found reason=$reason")
                    noteUserNotice("Задача не найдена.")
                }
            }
        }
    }

    private fun cancelRunIfMatches(taskId: String) {
        val snap = tracker.snapshot.value
        if (snap.planTaskId == taskId && tracker.isActive()) {
            VoxDebugLog.i("Plan", "delete cancels active run id=$taskId")
            // Clear without persisting PAUSED — the row is about to be removed.
            tracker.clear()
            cancelAgent()
            hideOverlayNow()
        }
    }

    private fun ensureCleanDetails(task: PlanTask): PlanTask {
        val clean = stripResumeAnnotations(task.details)
        if (clean == task.details || clean.isBlank()) return task
        return when (val edited = planRepository.edit(id = task.id, details = clean)) {
            is PlanMutationResult.Ok -> edited.value
            else -> task.copy(details = clean)
        }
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
        private const val RESUME_MARKER = "Уже сделано ранее"

        /** Removes nested resume hints so details stay the original user instruction. */
        fun stripResumeAnnotations(details: String): String {
            val text = details.trim()
            val idx = text.indexOf(RESUME_MARKER, ignoreCase = true)
            return if (idx < 0) text else text.substring(0, idx).trim()
        }
    }
}
