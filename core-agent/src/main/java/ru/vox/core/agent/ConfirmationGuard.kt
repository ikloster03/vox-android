package ru.vox.core.agent

/**
 * Divides tools into safe vs sensitive and requires an explicit spoken
 * confirmation before executing sensitive tools (messages, payments, destructive actions).
 * Phone calls are SAFE and must NOT go through this gate.
 */
class ConfirmationGuard(
    private val confirmPhrases: Set<String> = VoiceConfirmationMatcher.CONFIRM_PHRASES,
    private val cancelPhrases: Set<String> = VoiceConfirmationMatcher.CANCEL_PHRASES,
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
        val destructiveProjectsDelete =
            tool.name == VoxTasksTools.PROJECTS && VoxTasksTools.isProjectsDelete(arguments)
        val destructiveNotebooksDelete =
            tool.name == VoxNotesTools.NOTEBOOKS && VoxNotesTools.isNotebooksDelete(arguments)
        val requiresConfirmation =
            tool.sensitivity == ToolSensitivity.SENSITIVE ||
            destructiveProjectsDelete ||
            destructiveNotebooksDelete
        if (!requiresConfirmation) {
            return Decision.ALLOW
        }
        pending = PendingAction(tool.name, arguments, summary)
        return Decision.AWAIT_CONFIRMATION
    }

    fun onUserUtterance(utterance: String): Decision {
        if (pending == null) return Decision.ALLOW
        return when (VoiceConfirmationMatcher.match(utterance)) {
            VoiceConfirmationMatcher.Result.CONFIRM -> Decision.ALLOW
            VoiceConfirmationMatcher.Result.CANCEL -> {
                pending = null
                Decision.DENY
            }
            VoiceConfirmationMatcher.Result.UNKNOWN -> {
                // Fallback to exact phrase sets for custom injections in tests.
                val normalized = VoiceConfirmationMatcher.normalize(utterance)
                when {
                    confirmPhrases.any { normalized == it || normalized.startsWith("$it ") } ->
                        Decision.ALLOW
                    cancelPhrases.any { normalized == it || normalized.startsWith("$it ") } -> {
                        pending = null
                        Decision.DENY
                    }
                    else -> Decision.AWAIT_CONFIRMATION
                }
            }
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
        val DEFAULT_CONFIRM = VoiceConfirmationMatcher.CONFIRM_PHRASES
        val DEFAULT_CANCEL = VoiceConfirmationMatcher.CANCEL_PHRASES
    }
}
