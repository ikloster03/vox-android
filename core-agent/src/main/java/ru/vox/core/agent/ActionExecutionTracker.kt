package ru.vox.core.agent

import java.util.UUID
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ActionRunState {
    IDLE,
    RUNNING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELLED,
}

data class ActionStepBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    fun isValid(): Boolean = right > left && bottom > top
}

data class ActionStepEvent(
    val id: String = UUID.randomUUID().toString(),
    val type: String,
    val humanDescription: String,
    val packageName: String? = null,
    val bounds: ActionStepBounds? = null,
    val result: String? = null,
    val durationMs: Long? = null,
    val state: ActionRunState,
    val timestampMs: Long = System.currentTimeMillis(),
)

data class ActionRunSnapshot(
    val runId: String? = null,
    val instruction: String? = null,
    val title: String? = null,
    val state: ActionRunState = ActionRunState.IDLE,
    val currentStepLabel: String? = null,
    val lastCompletedStep: ActionStepEvent? = null,
    val targetBounds: ActionStepBounds? = null,
    val packageName: String? = null,
    val planTaskId: String? = null,
)

/**
 * Coordinates visual overlay updates, short step speech, and diagnostic logging
 * for automation runs. Pure Kotlin — Android I/O injected via [Listener].
 */
class ActionExecutionTracker(
    private val listener: Listener = Listener.NOOP,
    private val nowMs: () -> Long = { System.currentTimeMillis() },
) {
    interface Listener {
        fun onOverlay(snapshot: ActionRunSnapshot) {}
        fun onSpeakStep(phrase: String) {}
        fun onLog(tag: String, message: String) {}
        fun onPaused(snapshot: ActionRunSnapshot) {}
        fun onResumed(snapshot: ActionRunSnapshot) {}
        fun onCompleted(snapshot: ActionRunSnapshot) {}
        fun onFailed(snapshot: ActionRunSnapshot, reason: String?) {}
        fun onCancelled(snapshot: ActionRunSnapshot, reason: String?) {}

        companion object {
            val NOOP = object : Listener {}
        }
    }

    private val lock = Any()
    private val _snapshot = MutableStateFlow(ActionRunSnapshot())
    val snapshot: StateFlow<ActionRunSnapshot> = _snapshot.asStateFlow()

    private val lastSpoken = AtomicReference<String?>(null)
    private var stepStartedAt: Long = 0L

    fun isRunning(): Boolean = _snapshot.value.state == ActionRunState.RUNNING
    fun isPaused(): Boolean = _snapshot.value.state == ActionRunState.PAUSED
    fun isActive(): Boolean =
        _snapshot.value.state == ActionRunState.RUNNING ||
            _snapshot.value.state == ActionRunState.PAUSED

    fun throwIfPaused() {
        if (isPaused()) {
            throw ActionPausedException(_snapshot.value.lastCompletedStep?.humanDescription)
        }
    }

    fun start(
        instruction: String,
        title: String? = null,
        planTaskId: String? = null,
    ): ActionRunSnapshot = synchronized(lock) {
        lastSpoken.set(null)
        val next = ActionRunSnapshot(
            runId = UUID.randomUUID().toString(),
            instruction = instruction.trim(),
            title = title?.trim()?.ifBlank { null } ?: deriveTitle(instruction),
            state = ActionRunState.RUNNING,
            currentStepLabel = "Выполняю…",
            planTaskId = planTaskId,
        )
        publish(next, logTag = "ActionStep", logMsg = "state=RUNNING instruction=${next.instruction}")
        next
    }

    /**
     * Updates overlay target bounds / chip without a new spoken step
     * (used when a11y reports the clicked element's rect mid-tool).
     */
    fun updateTarget(
        bounds: ActionStepBounds?,
        packageName: String? = null,
        label: String? = null,
    ): ActionRunSnapshot = synchronized(lock) {
        val current = _snapshot.value
        if (current.state != ActionRunState.RUNNING && current.state != ActionRunState.PAUSED) {
            return current
        }
        val phrase = label?.let { ActionStepSpeechFormatter.forSpeech(it) }
        val next = current.copy(
            targetBounds = bounds ?: current.targetBounds,
            packageName = packageName ?: current.packageName,
            currentStepLabel = phrase?.takeIf { it.isNotBlank() } ?: current.currentStepLabel,
        )
        publish(
            next,
            logTag = "ActionStep",
            logMsg = "target pkg=${next.packageName ?: "-"} bounds=${formatBounds(next.targetBounds)} " +
                "label=${next.currentStepLabel ?: "-"}",
        )
        next
    }

    fun beginStep(
        type: String,
        humanDescription: String,
        packageName: String? = null,
        bounds: ActionStepBounds? = null,
        speak: Boolean = true,
    ): ActionStepEvent = synchronized(lock) {
        throwIfPausedLocked()
        val current = _snapshot.value
        require(current.state == ActionRunState.RUNNING) {
            "beginStep requires RUNNING, was ${current.state}"
        }
        stepStartedAt = nowMs()
        val phrase = ActionStepSpeechFormatter.forSpeech(humanDescription)
        val event = ActionStepEvent(
            type = type,
            humanDescription = phrase,
            packageName = packageName,
            bounds = bounds,
            state = ActionRunState.RUNNING,
            timestampMs = stepStartedAt,
        )
        val next = current.copy(
            currentStepLabel = phrase,
            targetBounds = bounds,
            packageName = packageName ?: current.packageName,
        )
        publish(
            next,
            logTag = "ActionStep",
            logMsg = "begin type=$type desc=$phrase pkg=${packageName ?: "-"} " +
                "bounds=${formatBounds(bounds)}",
        )
        if (speak) speakDeduped(phrase)
        event
    }

    fun completeStep(
        event: ActionStepEvent,
        result: String = "ok",
        speak: Boolean = false,
    ): ActionStepEvent = synchronized(lock) {
        val duration = (nowMs() - stepStartedAt).coerceAtLeast(0L)
        val completed = event.copy(
            result = result,
            durationMs = duration,
            state = ActionRunState.RUNNING,
        )
        val current = _snapshot.value
        val next = current.copy(
            lastCompletedStep = completed,
            currentStepLabel = completed.humanDescription,
        )
        publish(
            next,
            logTag = "ActionStep",
            logMsg = "complete type=${completed.type} result=$result " +
                "durationMs=$duration desc=${completed.humanDescription}",
        )
        if (speak) speakDeduped(completed.humanDescription)
        completed
    }

    fun pause(reason: String = "user"): ActionRunSnapshot = synchronized(lock) {
        val current = _snapshot.value
        if (current.state != ActionRunState.RUNNING) return current
        val label = ActionStepSpeechFormatter.onPauseChip()
        val next = current.copy(
            state = ActionRunState.PAUSED,
            currentStepLabel = label,
            targetBounds = null,
        )
        publish(
            next,
            logTag = "ActionStep",
            logMsg = "state=PAUSED reason=$reason last=${current.lastCompletedStep?.humanDescription}",
        )
        speakDeduped(ActionStepSpeechFormatter.paused())
        listener.onPaused(next)
        next
    }

    fun resume(): ActionRunSnapshot = synchronized(lock) {
        val current = _snapshot.value
        if (current.state != ActionRunState.PAUSED) return current
        val next = current.copy(
            state = ActionRunState.RUNNING,
            currentStepLabel = ActionStepSpeechFormatter.resumed(),
        )
        publish(next, logTag = "ActionStep", logMsg = "state=RESUMED")
        speakDeduped(ActionStepSpeechFormatter.resumed())
        listener.onResumed(next)
        next
    }

    fun complete(): ActionRunSnapshot = synchronized(lock) {
        val current = _snapshot.value
        if (current.state == ActionRunState.IDLE || current.state == ActionRunState.COMPLETED) {
            return current
        }
        val next = current.copy(
            state = ActionRunState.COMPLETED,
            currentStepLabel = ActionStepSpeechFormatter.completed(),
            targetBounds = null,
        )
        publish(next, logTag = "ActionStep", logMsg = "state=COMPLETED")
        listener.onCompleted(next)
        // Clear overlay after a completed run (listener may fade).
        publish(
            ActionRunSnapshot(
                lastCompletedStep = next.lastCompletedStep,
                state = ActionRunState.IDLE,
            ),
            logTag = "ActionOverlay",
            logMsg = "hide after COMPLETED",
            notifyOverlay = true,
        )
        next
    }

    fun fail(reason: String?): ActionRunSnapshot = synchronized(lock) {
        val current = _snapshot.value
        val next = current.copy(
            state = ActionRunState.FAILED,
            currentStepLabel = ActionStepSpeechFormatter.failed(reason),
            targetBounds = null,
        )
        publish(
            next,
            logTag = "ActionStep",
            logMsg = "state=FAILED reason=${reason ?: "-"}",
        )
        listener.onFailed(next, reason)
        publish(
            ActionRunSnapshot(
                lastCompletedStep = next.lastCompletedStep,
                state = ActionRunState.IDLE,
            ),
            logTag = "ActionOverlay",
            logMsg = "hide after FAILED",
            notifyOverlay = true,
        )
        next
    }

    /**
     * Explicit user stop (overlay Stop button). Ends the run as CANCELLED —
     * not PAUSED — so resume is not offered for this interruption.
     */
    fun cancel(reason: String = "overlay_stop"): ActionRunSnapshot = synchronized(lock) {
        val current = _snapshot.value
        if (
            current.state == ActionRunState.IDLE ||
            current.state == ActionRunState.COMPLETED ||
            current.state == ActionRunState.CANCELLED
        ) {
            return current
        }
        val next = current.copy(
            state = ActionRunState.CANCELLED,
            currentStepLabel = ActionStepSpeechFormatter.cancelled(),
            targetBounds = null,
        )
        publish(
            next,
            logTag = "ActionStep",
            logMsg = "state=CANCELLED reason=$reason last=${current.lastCompletedStep?.humanDescription}",
        )
        listener.onCancelled(next, reason)
        publish(
            ActionRunSnapshot(
                lastCompletedStep = next.lastCompletedStep,
                state = ActionRunState.IDLE,
            ),
            logTag = "ActionOverlay",
            logMsg = "hide after CANCELLED",
            notifyOverlay = true,
        )
        next
    }

    fun lastActionSummary(): String {
        val snap = _snapshot.value
        val last = snap.lastCompletedStep
        val status = when (snap.state) {
            ActionRunState.RUNNING -> "сейчас выполняется"
            ActionRunState.PAUSED -> "на паузе"
            ActionRunState.COMPLETED -> "завершена"
            ActionRunState.FAILED -> "завершилась с ошибкой"
            ActionRunState.CANCELLED -> "отменена"
            ActionRunState.IDLE -> if (last == null) "нет активной задачи" else "простаивает"
        }
        return if (last == null) {
            "Последний шаг неизвестен. Статус: $status."
        } else {
            "Последний шаг: ${last.humanDescription}. Статус: $status."
        }
    }

    fun clear() = synchronized(lock) {
        lastSpoken.set(null)
        publish(ActionRunSnapshot(), logTag = "ActionOverlay", logMsg = "clear")
    }

    private fun throwIfPausedLocked() {
        if (_snapshot.value.state == ActionRunState.PAUSED) {
            throw ActionPausedException(_snapshot.value.lastCompletedStep?.humanDescription)
        }
    }

    private fun publish(
        next: ActionRunSnapshot,
        logTag: String,
        logMsg: String,
        notifyOverlay: Boolean = true,
    ) {
        _snapshot.value = next
        listener.onLog(logTag, logMsg)
        if (notifyOverlay) listener.onOverlay(next)
    }

    private fun speakDeduped(phrase: String) {
        val clean = ActionStepSpeechFormatter.forSpeech(phrase)
        if (clean.isBlank()) return
        val prev = lastSpoken.get()
        if (prev == clean) return
        lastSpoken.set(clean)
        listener.onSpeakStep(clean)
    }

    private fun formatBounds(bounds: ActionStepBounds?): String =
        bounds?.let { "[${it.left},${it.top},${it.right},${it.bottom}]" } ?: "-"

    private fun deriveTitle(instruction: String): String {
        val clean = ActionStepSpeechFormatter.forSpeech(instruction, 48)
        return clean.ifBlank { "Задача" }
    }
}

class ActionPausedException(
    val lastCompletedStep: String?,
) : RuntimeException("Action paused (last=$lastCompletedStep)")
