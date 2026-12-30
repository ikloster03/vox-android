package ru.vox.assistant.ui.assistant

import ru.vox.assistant.data.PlanRepository
import ru.vox.assistant.data.PlanTask
import ru.vox.assistant.data.PlanTaskStatus
import ru.vox.core.agent.ActionExecutionTracker
import ru.vox.core.agent.ActionRunSnapshot
import ru.vox.core.agent.ActionRunState
import ru.vox.core.agent.ActionStepBounds
import ru.vox.core.agent.ActionStepSpeechFormatter
import ru.vox.core.agent.AgentTurnOutcome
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
) {
    @Volatile
    private var userOverlayStopInFlight: Boolean = false

    /** Survives [tracker.fail] going IDLE so continuation / confirm can re-arm. */
    @Volatile
    private var lastPlanTaskId: String? = null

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
    fun beginUserTask(instruction: String, planTaskId: String? = null) {
        val trimmed = instruction.trim()
        if (trimmed.isEmpty()) return

        val existing = planTaskId?.takeIf { it.isNotBlank() }?.let { planRepository.find(it) }
        val resolvedId: String
        val trackerInstruction: String
        val trackerTitle: String?

        if (existing != null) {
            val cleanDetails = stripResumeAnnotations(existing.details).ifBlank { existing.details }
            if (cleanDetails != existing.details) {
                planRepository.edit(idOrTitle = existing.id, details = cleanDetails)
            }
            planRepository.markInProgress(existing.id)
            resolvedId = existing.id
            trackerInstruction = cleanDetails
            trackerTitle = existing.title
            // Restore unconfirmed sends after process restart / Plan resume.
            // Scoped to this Plan row — other entries' pending stays intact.
            if (existing.unconfirmedTelegramSends.isNotEmpty()) {
                TelegramResumeSendGuard.restoreFromPlan(
                    resolvedId,
                    existing.unconfirmedTelegramSends,
                )
                AssistRuntime.resumeGuardAllowAsk = true
                VoxDebugLog.i(
                    "Plan",
                    "restored ${existing.unconfirmedTelegramSends.size} unconfirmed telegram send(s) " +
                        "for planTaskId=$resolvedId",
                )
            } else {
                AssistRuntime.resumeGuardAllowAsk = false
            }
        } else {
            AssistRuntime.resumeGuardAllowAsk = false
            val matchInProgress = planRepository.list().firstOrNull {
                it.status == PlanTaskStatus.IN_PROGRESS &&
                    it.details.equals(trimmed, ignoreCase = true)
            }
            if (matchInProgress != null) {
                resolvedId = matchInProgress.id
                trackerInstruction = matchInProgress.details
                trackerTitle = matchInProgress.title
            } else {
                resolvedId = planRepository.add(
                    title = ActionStepSpeechFormatter.forSpeech(trimmed, 48)
                        .ifBlank { "Задача" },
                    details = trimmed,
                    status = PlanTaskStatus.IN_PROGRESS,
                ).id
                trackerInstruction = trimmed
                trackerTitle = null
            }
        }

        // Same-task resume: drop tracker quietly (already IN_PROGRESS in repo).
        // Different active run: persist that other task as PAUSED, then start.
        val priorId = tracker.snapshot.value.planTaskId
        when {
            tracker.isActive() && priorId == resolvedId -> {
                VoxDebugLog.i("Plan", "resume same planTaskId=$resolvedId — clear tracker without supersede")
                tracker.clear()
            }
            tracker.isPaused() -> {
                VoxDebugLog.w(
                    "ActionStep",
                    "beginUserTask while PAUSED — persisting prior pause then starting new run",
                )
                persistPaused(tracker.snapshot.value, reason = "superseded")
                tracker.clear()
            }
            tracker.isRunning() -> {
                VoxDebugLog.w(
                    "ActionStep",
                    "beginUserTask while RUNNING — interrupting prior run into Plan",
                )
                persistPaused(tracker.snapshot.value, reason = "interrupted")
                tracker.fail("interrupted_by_new_task")
            }
        }

        lastPlanTaskId = resolvedId
        VoxDebugLog.i(
            "Plan",
            "beginUserTask planTaskId=$resolvedId instruction=${trackerInstruction.take(80)}",
        )
        AssistRuntime.toggleFlapGuard.reset()
        tracker.start(
            instruction = trackerInstruction,
            title = trackerTitle,
            planTaskId = resolvedId,
        )
    }

    fun noteToolStep(
        toolName: String,
        argsJson: String,
        spokenOverride: String? = null,
    ) {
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
            val id = snap.planTaskId
            val last = snap.lastCompletedStep?.humanDescription ?: snap.currentStepLabel
            tracker.cancel(reason = "overlay_stop")
            if (!id.isNullOrBlank()) {
                planRepository.markCancelled(
                    idOrTitle = id,
                    lastCompletedStep = last,
                )
                VoxDebugLog.i("Plan", "markCancelled id=$id reason=overlay_stop")
            }
            hideOverlayNow()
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
        } else {
            persistPaused(snap, reason = reason)
        }
        hideOverlayNow()
    }

    fun getLastAction(): ToolResult = ToolResult.Ok(tracker.lastActionSummary())

    fun listPlanTasks(): ToolResult = ToolResult.Ok(planRepository.formatListForTool())

    fun addPlanTask(title: String, details: String, note: String?): ToolResult {
        val task = planRepository.add(title = title, details = details, scheduledNote = note)
        return ToolResult.Ok("Добавил задачу в план: ${task.title}")
    }

    fun editPlanTask(
        idOrTitle: String,
        title: String?,
        details: String?,
        note: String?,
    ): ToolResult {
        val updated = planRepository.edit(
            idOrTitle = idOrTitle,
            title = title,
            details = details,
            scheduledNote = note,
        ) ?: return ToolResult.Err("Задача не найдена: $idOrTitle")
        return ToolResult.Ok("Обновил задачу «${updated.title}»")
    }

    fun deletePlanTask(idOrTitle: String): ToolResult {
        val task = planRepository.find(idOrTitle)
            ?: return ToolResult.Err("Задача не найдена: $idOrTitle")
        cancelRunIfMatches(task.id)
        val ok = planRepository.delete(task.id)
        if (ok) {
            TelegramResumeSendGuard.clearForPlan(task.id)
        }
        return if (ok) {
            ToolResult.Ok("Удалил задачу: ${task.title}")
        } else {
            ToolResult.Err("Задача не найдена: $idOrTitle")
        }
    }

    /**
     * Deletes a Plan task from UI. Cancels the agent and clears overlay when the
     * task is the active/paused run.
     */
    fun deletePlanTaskFromUi(taskId: String): Boolean {
        val task = planRepository.find(taskId) ?: return false
        cancelRunIfMatches(task.id)
        val ok = planRepository.delete(task.id)
        if (ok) TelegramResumeSendGuard.clearForPlan(task.id)
        return ok
    }

    /** Active Plan row id for tying unconfirmed Telegram sends. */
    fun activePlanTaskId(): String? =
        tracker.snapshot.value.planTaskId ?: lastPlanTaskId

    /**
     * Persist current [TelegramResumeSendGuard] entries for the active Plan row
     * only (no message text in logs). Called after unconfirmed / verified send paths.
     */
    fun persistUnconfirmedTelegramSends() {
        val id = activePlanTaskId() ?: return
        val snap = TelegramResumeSendGuard.snapshotForPlan(id)
        planRepository.setUnconfirmedTelegramSends(id, snap)
        VoxDebugLog.i(
            "Plan",
            "persist unconfirmedTelegramSends count=${snap.size} id=$id",
        )
    }

    /**
     * Marks task IN_PROGRESS, starts tracker, returns LLM-facing instruction
     * so the current ReAct loop can continue the work.
     */
    fun resumePlanTask(idOrTitle: String?): ToolResult {
        val task = resolveResumable(idOrTitle)
            ?: return ToolResult.Err(
                if (idOrTitle.isNullOrBlank()) {
                    "Нет запаузенных задач для продолжения."
                } else {
                    "Задача не найдена: $idOrTitle"
                },
            )
        val clean = ensureCleanDetails(task)
        planRepository.markInProgress(clean.id)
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

    data class UiResume(
        val planTaskId: String,
        val agentText: String,
    )

    /**
     * Re-arms the same Plan row after exhaustion / pause so a later
     * [onAgentTurnFinished] can apply [AgentTurnOutcome.Completed].
     * No duplicate Plan entry.
     */
    fun currentRunInstruction(): String? =
        tracker.snapshot.value.instruction?.takeIf { it.isNotBlank() }
            ?: lastPlanTaskId?.let { planRepository.find(it)?.details }

    fun rearmCurrentRun() {
        val id = tracker.snapshot.value.planTaskId ?: lastPlanTaskId ?: return
        val task = planRepository.find(id) ?: return
        if (task.status == ru.vox.assistant.data.PlanTaskStatus.COMPLETED ||
            task.status == ru.vox.assistant.data.PlanTaskStatus.CANCELLED
        ) {
            return
        }
        if (tracker.isRunning() && tracker.snapshot.value.planTaskId == id) {
            return
        }
        beginUserTask(task.details, planTaskId = id)
    }

    fun onAgentTurnFinished(outcome: AgentTurnOutcome) {
        val id = tracker.snapshot.value.planTaskId
        when (outcome) {
            AgentTurnOutcome.Completed -> {
                if (tracker.isRunning()) {
                    tracker.complete()
                    if (!id.isNullOrBlank()) {
                        planRepository.markCompleted(id)
                        TelegramResumeSendGuard.clearForPlan(id)
                        AssistRuntime.resumeGuardAllowAsk = false
                        VoxDebugLog.i("Plan", "markCompleted id=$id")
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
            AgentTurnOutcome.Exhausted -> {
                when {
                    tracker.isRunning() -> {
                        // fail() → onFailed → persistPaused (recoverable)
                        tracker.fail(outcome.javaClass.simpleName.lowercase())
                        hideOverlayNow()
                    }
                    tracker.isPaused() -> {
                        persistPaused(
                            tracker.snapshot.value,
                            reason = "${outcome.javaClass.simpleName.lowercase()}_while_paused",
                        )
                        hideOverlayNow()
                    }
                }
            }
        }
    }

    private fun resolveResumable(idOrTitle: String?): PlanTask? {
        val task = when {
            !idOrTitle.isNullOrBlank() -> planRepository.find(idOrTitle)
            else -> planRepository.latestPaused()
        } ?: return null
        return if (
            task.status == PlanTaskStatus.PAUSED ||
            task.status == PlanTaskStatus.PLANNED
        ) {
            task
        } else {
            null
        }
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
        val saved = planRepository.savePausedFromRun(
            instruction = cleanInstruction,
            title = snapshot.title,
            lastCompletedStep = snapshot.lastCompletedStep?.humanDescription
                ?: snapshot.currentStepLabel,
            existingTaskId = snapshot.planTaskId,
        )
        val sends = TelegramResumeSendGuard.snapshotForPlan(saved.id)
        if (sends.isNotEmpty()) {
            planRepository.setUnconfirmedTelegramSends(saved.id, sends)
        }
        VoxDebugLog.i(
            "Plan",
            "paused task id=${saved.id} reason=$reason last=${saved.lastCompletedStep} " +
                "unconfirmedSends=${sends.size}",
        )
        hideOverlayNow()
    }

    private fun cancelRunIfMatches(taskId: String) {
        val snap = tracker.snapshot.value
        if (snap.planTaskId == taskId && tracker.isActive()) {
            VoxDebugLog.i("Plan", "delete cancels active run id=$taskId")
            // Clear without persisting PAUSED — the row is about to be removed.
            tracker.clear()
            cancelAgent()
        }
        hideOverlayNow()
    }

    private fun ensureCleanDetails(task: PlanTask): PlanTask {
        val clean = stripResumeAnnotations(task.details)
        if (clean == task.details || clean.isBlank()) return task
        return planRepository.edit(idOrTitle = task.id, details = clean) ?: task.copy(details = clean)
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
