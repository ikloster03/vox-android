package ru.vox.core.agent

/**
 * Compact in-turn progress for goal-driven ReAct: goal, completion criteria,
 * and short done/remaining notes — not a full history dump.
 */
class TaskProgressTracker {
    data class State(
        val goal: String = "",
        val completionCriteria: String = "",
        val doneSteps: List<String> = emptyList(),
        val remainingHint: String = "",
        val currentStep: String = "",
    )

    @Volatile
    private var state: State = State()

    fun current(): State = state

    fun clear() {
        state = State()
    }

    fun update(
        goal: String? = null,
        completionCriteria: String? = null,
        doneStep: String? = null,
        remainingHint: String? = null,
        currentStep: String? = null,
        replaceDone: List<String>? = null,
    ): State {
        val prev = state
        val nextDone = when {
            replaceDone != null -> replaceDone.map { it.trim() }.filter { it.isNotEmpty() }
            !doneStep.isNullOrBlank() -> (prev.doneSteps + doneStep.trim()).distinct().takeLast(MAX_DONE)
            else -> prev.doneSteps
        }
        state = prev.copy(
            goal = goal?.trim()?.takeIf { it.isNotEmpty() } ?: prev.goal,
            completionCriteria = completionCriteria?.trim()?.takeIf { it.isNotEmpty() }
                ?: prev.completionCriteria,
            doneSteps = nextDone,
            remainingHint = remainingHint?.trim()?.takeIf { it.isNotEmpty() } ?: prev.remainingHint,
            currentStep = currentStep?.trim()?.takeIf { it.isNotEmpty() } ?: prev.currentStep,
        )
        return state
    }

    fun isEmpty(): Boolean =
        state.goal.isBlank() && state.completionCriteria.isBlank() && state.doneSteps.isEmpty()

    fun summaryForPrompt(locale: AgentLocale = AgentLocale.RU): String? {
        if (isEmpty()) return null
        val s = state
        return buildString {
            append(header(locale))
            if (s.goal.isNotBlank()) {
                append('\n')
                append(labelGoal(locale))
                append(s.goal)
            }
            if (s.completionCriteria.isNotBlank()) {
                append('\n')
                append(labelCriteria(locale))
                append(s.completionCriteria)
            }
            if (s.doneSteps.isNotEmpty()) {
                append('\n')
                append(labelDone(locale))
                append(s.doneSteps.joinToString("; "))
            }
            if (s.currentStep.isNotBlank()) {
                append('\n')
                append(labelCurrent(locale))
                append(s.currentStep)
            }
            if (s.remainingHint.isNotBlank()) {
                append('\n')
                append(labelRemaining(locale))
                append(s.remainingHint)
            }
        }
    }

    fun summaryForContinuation(): String {
        val s = state
        return buildString {
            if (s.goal.isNotBlank()) append("goal=${s.goal}")
            if (s.completionCriteria.isNotBlank()) {
                if (isNotEmpty()) append("; ")
                append("criteria=${s.completionCriteria}")
            }
            if (s.doneSteps.isNotEmpty()) {
                if (isNotEmpty()) append("; ")
                append("done=${s.doneSteps.joinToString(" → ")}")
            }
            if (s.currentStep.isNotBlank()) {
                if (isNotEmpty()) append("; ")
                append("current=${s.currentStep}")
            }
        }.ifBlank { "progress unknown" }
    }

    companion object {
        const val MAX_DONE = 8

        private fun header(locale: AgentLocale): String = when (locale) {
            AgentLocale.RU -> "Прогресс задачи (только актуальное):"
            AgentLocale.EN -> "Task progress (current only):"
        }

        private fun labelGoal(locale: AgentLocale): String = when (locale) {
            AgentLocale.RU -> "Цель: "
            AgentLocale.EN -> "Goal: "
        }

        private fun labelCriteria(locale: AgentLocale): String = when (locale) {
            AgentLocale.RU -> "Критерий завершения: "
            AgentLocale.EN -> "Completion criteria: "
        }

        private fun labelDone(locale: AgentLocale): String = when (locale) {
            AgentLocale.RU -> "Сделано: "
            AgentLocale.EN -> "Done: "
        }

        private fun labelCurrent(locale: AgentLocale): String = when (locale) {
            AgentLocale.RU -> "Сейчас: "
            AgentLocale.EN -> "Now: "
        }

        private fun labelRemaining(locale: AgentLocale): String = when (locale) {
            AgentLocale.RU -> "Осталось: "
            AgentLocale.EN -> "Remaining: "
        }
    }
}
