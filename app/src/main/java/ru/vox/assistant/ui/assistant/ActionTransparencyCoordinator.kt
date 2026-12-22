package ru.vox.assistant.ui.assistant

import ru.vox.assistant.data.PlanRepository
import ru.vox.assistant.data.PlanTask
import ru.vox.assistant.data.PlanTaskStatus
import ru.vox.core.agent.ActionExecutionTracker
import ru.vox.core.agent.ActionRunSnapshot
import ru.vox.core.agent.ActionRunState
import ru.vox.core.agent.ActionStepBounds
import ru.vox.core.agent.ActionStepSpeechFormatter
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
 * - Pause / fail / cancel / interruption always land as [PlanTaskStatus.PAUSED]
 *   so the Plan tab never loses an abandoned run.
 */
class ActionTransparencyCoordinator(
    private val planRepository: PlanRepository,
    private val speakStep: (String) -> Unit,
    private val cancelAgent: () -> Unit,
) {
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

    fun beginUserTask(instruction: String, planTaskId: String? = null) {
        val trimmed = instruction.trim()
        if (trimmed.isEmpty()) return

        // A stale PAUSED/RUNNING tracker must not silently swallow a new user request.
        if (tracker.isPaused()) {
            VoxDebugLog.w(
                "ActionStep",
                "beginUserTask while PAUSED — persisting prior pause then starting new run",
            )
            persistPaused(tracker.snapshot.value, reason = "superseded")
            tracker.clear()
        } else if (tracker.isRunning()) {
            VoxDebugLog.w(
                "ActionStep",
                "beginUserTask while RUNNING — interrupting prior run into Plan",
            )
            persistPaused(tracker.snapshot.value, reason = "interrupted")
            tracker.fail("interrupted_by_new_task")
        }

        val taskId = when {
            !planTaskId.isNullOrBlank() -> {
                planRepository.markInProgress(planTaskId)
                planTaskId
            }
            else -> {
                val existingInProgress = planRepository.list().firstOrNull {
                    it.status == PlanTaskStatus.IN_PROGRESS &&
                        it.details.equals(trimmed, ignoreCase = true)
                }
                if (existingInProgress != null) {
                    existingInProgress.id
                } else {
                    planRepository.add(
                        title = ActionStepSpeechFormatter.forSpeech(trimmed, 48)
                            .ifBlank { "Задача" },
                        details = trimmed,
                        status = PlanTaskStatus.IN_PROGRESS,
                    ).id
                }
            }
        }
        VoxDebugLog.i("Plan", "beginUserTask planTaskId=$taskId instruction=${trimmed.take(80)}")
        tracker.start(instruction = trimmed, planTaskId = taskId)
    }

    fun noteToolStep(toolName: String, argsJson: String) {
        if (!tracker.isRunning()) {
            VoxDebugLog.w("ActionStep", "noteToolStep skipped — tracker not RUNNING tool=$toolName")
            return
        }
        runCatching {
            val phrase = ActionStepSpeechFormatter.fromTool(toolName, argsJson)
            val step = tracker.beginStep(type = toolName, humanDescription = phrase)
            tracker.completeStep(step)
        }.onFailure {
            VoxDebugLog.e("ActionStep", "noteToolStep failed tool=$toolName: ${it.message}")
        }
    }

    fun pauseFromUserIntervention() {
        if (!tracker.isRunning()) return
        VoxDebugLog.i("ActionStep", "auto-pause from user intervention")
        tracker.pause(reason = "user_intervention")
        cancelAgent()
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
        val ok = planRepository.delete(idOrTitle)
        return if (ok) {
            ToolResult.Ok("Удалил задачу: $idOrTitle")
        } else {
            ToolResult.Err("Задача не найдена: $idOrTitle")
        }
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
        planRepository.markInProgress(task.id)
        if (tracker.isPaused() && tracker.snapshot.value.planTaskId == task.id) {
            tracker.resume()
        } else {
            if (tracker.isActive()) {
                persistPaused(tracker.snapshot.value, reason = "superseded_by_resume")
                tracker.clear()
            }
            tracker.start(
                instruction = task.details,
                title = task.title,
                planTaskId = task.id,
            )
        }
        return ToolResult.Ok(buildResumeMessage(task))
    }

    fun buildResumeInstruction(task: PlanTask): String = buildString {
        append(task.details.trim())
        val last = task.lastCompletedStep
        if (!last.isNullOrBlank()) {
            append("\nУже сделано ранее: ")
            append(last)
            append(". Продолжи со следующего шага, не повторяя завершённое.")
        }
    }

    fun prepareUiResume(task: PlanTask): String {
        planRepository.markInProgress(task.id)
        if (tracker.isActive()) {
            persistPaused(tracker.snapshot.value, reason = "superseded_by_ui_resume")
            tracker.clear()
        }
        tracker.start(
            instruction = task.details,
            title = task.title,
            planTaskId = task.id,
        )
        return buildResumeInstruction(task)
    }

    fun onAgentTurnFinished(success: Boolean) {
        val id = tracker.snapshot.value.planTaskId
        when {
            success && tracker.isRunning() -> {
                tracker.complete()
                if (!id.isNullOrBlank()) {
                    planRepository.markCompleted(id)
                    VoxDebugLog.i("Plan", "markCompleted id=$id")
                }
            }
            !success && tracker.isRunning() -> {
                // fail() → onFailed → persistPaused
                tracker.fail("agent_error")
            }
            !success && tracker.isPaused() -> {
                persistPaused(tracker.snapshot.value, reason = "agent_error_while_paused")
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
        append("Инструкция: ${task.details}. ")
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
        val saved = planRepository.savePausedFromRun(
            instruction = instruction,
            title = snapshot.title,
            lastCompletedStep = snapshot.lastCompletedStep?.humanDescription
                ?: snapshot.currentStepLabel,
            existingTaskId = snapshot.planTaskId,
        )
        VoxDebugLog.i(
            "Plan",
            "paused task id=${saved.id} reason=$reason last=${saved.lastCompletedStep}",
        )
    }

    private fun pushOverlay(snapshot: ActionRunSnapshot) {
        val visible = snapshot.state == ActionRunState.RUNNING ||
            snapshot.state == ActionRunState.PAUSED
        val bounds = snapshot.targetBounds
        val state = OverlayHighlightState(
            visible = visible,
            paused = snapshot.state == ActionRunState.PAUSED,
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
            "render request visible=$visible paused=${state.paused} label=${state.label}",
        )
        service.updateHighlight(state)
        if (!visible) service.hideHighlightSoon()
    }
}
