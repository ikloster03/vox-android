package ru.vox.core.agent

/**
 * Divides tools into safe vs sensitive and requires an explicit spoken
 * confirmation before executing sensitive tools (messages, payments, destructive actions).
 * Phone calls are SAFE and must NOT go through this gate.
 *
 * Pending-utterance decisions go solely through [VoiceConfirmationMatcher] —
 * no permissive prefix fallback.
 */
class ConfirmationGuard {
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

    @Synchronized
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

    /**
     * ALLOW transfers ownership of this exact request to one caller. A reply
     * racing clear or replacement cannot approve a new, even identical, request.
     */
    @Synchronized
    fun resolveAndConsume(expected: PendingAction, utterance: String): Decision {
        if (pending !== expected) return Decision.DENY
        val decision = when (VoiceConfirmationMatcher.match(utterance)) {
            VoiceConfirmationMatcher.Result.CONFIRM -> Decision.ALLOW
            VoiceConfirmationMatcher.Result.CANCEL -> Decision.DENY
            VoiceConfirmationMatcher.Result.UNKNOWN -> return Decision.AWAIT_CONFIRMATION
        }
        pending = null
        return decision
    }

    @Synchronized
    fun clear() {
        pending = null
    }

    companion object {
        val DEFAULT_CONFIRM = VoiceConfirmationMatcher.CONFIRM_PHRASES
        val DEFAULT_CANCEL = VoiceConfirmationMatcher.CANCEL_PHRASES
    }
}
