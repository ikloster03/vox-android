package ru.vox.core.agent

/**
 * Divides tools into safe vs sensitive and requires an explicit spoken
 * confirmation ("да" / "отмена") before executing sensitive tools.
 */
class ConfirmationGuard(
    private val confirmPhrases: Set<String> = DEFAULT_CONFIRM,
    private val cancelPhrases: Set<String> = DEFAULT_CANCEL,
) {
    enum class Decision {
        ALLOW,
        DENY,
        AWAIT_CONFIRMATION,
    }

    data class PendingAction(
        val toolName: String,
        val arguments: String,
        val summary: String,
    )

    @Volatile
    var pending: PendingAction? = null
        private set

    fun classify(tool: AgentTool): ToolSensitivity = tool.sensitivity

    fun beforeExecute(tool: AgentTool, arguments: String, summary: String): Decision {
        if (tool.sensitivity == ToolSensitivity.SAFE) {
            return Decision.ALLOW
        }
        pending = PendingAction(tool.name, arguments, summary)
        return Decision.AWAIT_CONFIRMATION
    }

    fun onUserUtterance(utterance: String): Decision {
        val normalized = utterance.trim().lowercase()
        if (pending == null) return Decision.ALLOW
        return when {
            confirmPhrases.any { normalized == it || normalized.startsWith("$it ") } -> {
                Decision.ALLOW
            }
            cancelPhrases.any { normalized == it || normalized.startsWith("$it ") } -> {
                pending = null
                Decision.DENY
            }
            else -> Decision.AWAIT_CONFIRMATION
        }
    }

    fun consumePending(): PendingAction? {
        val value = pending
        pending = null
        return value
    }

    fun clear() {
        pending = null
    }

    companion object {
        val DEFAULT_CONFIRM = setOf("да", "подтверждаю", "подтвердить", "yes", "ok", "хорошо")
        val DEFAULT_CANCEL = setOf("отмена", "отменить", "нет", "cancel", "стоп")
    }
}
