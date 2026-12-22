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
                speakStep(phrase)
            }

            override fun onLog(tag: String, message: String) {
                VoxDebugLog.i(tag, message)
            }

            override fun onPaused(snapshot: ActionRunSnapshot) {
                persistPaused(snapshot)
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
        if (tracker.isRunning() || tracker.isPaused()) return
        tracker.start(instruction = instruction, planTaskId = planTaskId)
    }

    fun noteToolStep(toolName: String, argsJson: String) {
        if (!tracker.isRunning()) return
        runCatching {
            val phrase = ActionStepSpeechFormatter.fromTool(toolName, argsJson)
            val step = tracker.beginStep(type = toolName, humanDescription = phrase)
            tracker.completeStep(step)
        }
    }

    fun pauseFromUserIntervention() {
        if (!tracker.isRunning()) return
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
                if (!id.isNullOrBlank()) planRepository.markCompleted(id)
            }
            !success && tracker.isRunning() -> tracker.fail(null)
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

    private fun persistPaused(snapshot: ActionRunSnapshot) {
        val instruction = snapshot.instruction ?: return
        val saved = planRepository.savePausedFromRun(
            instruction = instruction,
            title = snapshot.title,
            lastCompletedStep = snapshot.lastCompletedStep?.humanDescription,
            existingTaskId = snapshot.planTaskId,
        )
        VoxDebugLog.i(
            "Plan",
            "paused task id=${saved.id} last=${saved.lastCompletedStep}",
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
