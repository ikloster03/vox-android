package ru.vox.core.agent

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import vox.domain.ActionIdentity
import vox.domain.ActionSafety
import vox.domain.Authorization
import vox.domain.ConsentSession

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

    private val session = ConsentSession<PendingAction>()
    val pending: PendingAction? get() = session.pending?.payload

    fun classify(tool: AgentTool): ToolSensitivity = tool.sensitivity

    fun requiresConfirmation(tool: AgentTool, arguments: String): Boolean =
        ActionSafety.decide(
            sensitive = classify(tool) == ToolSensitivity.SENSITIVE,
            destructive = when (tool.name) {
                VoxTasksTools.PROJECTS -> VoxTasksTools.isProjectsDelete(arguments)
                VoxNotesTools.NOTEBOOKS -> VoxNotesTools.isNotebooksDelete(arguments)
                BuiltinTools.DELETE_PLAN_TASK, BuiltinTools.FORGET_FACT,
                VoxTasksTools.DELETE, VoxNotesTools.DELETE -> true
                else -> false
            },
        ) == Authorization.CONFIRM

    private fun canonical(element: JsonElement): JsonElement = when (element) {
        is JsonObject -> JsonObject(element.toSortedMap().mapValues { canonical(it.value) })
        is JsonArray -> JsonArray(element.map(::canonical))
        else -> element
    }

    private fun PendingAction.identity(): ActionIdentity? {
        val fields = try {
            Json.parseToJsonElement(arguments) as? JsonObject ?: return null
        } catch (_: SerializationException) {
            return null
        }
        val normalized = canonical(fields).toString()
        val target = listOf("id", "id_or_title", "name", "query", "task_id_or_title", "note_id_or_title")
            .firstNotNullOfOrNull { fields[it]?.toString() } ?: normalized
        return ActionIdentity(toolName, target, normalized)
    }

    @Synchronized
    fun beforeExecute(tool: AgentTool, arguments: String, summary: String): Decision {
        session.clear()
        if (!requiresConfirmation(tool, arguments)) return Decision.ALLOW
        val request = PendingAction(tool.name, arguments, summary)
        session.publish(request.identity() ?: return Decision.DENY, request)
        return Decision.AWAIT_CONFIRMATION
    }

    @Synchronized
    fun resolveAndConsume(expected: PendingAction, utterance: String): Decision {
        val request = session.pending ?: return Decision.DENY
        if (request.payload !== expected) return Decision.DENY
        val approved = when (VoiceConfirmationMatcher.match(utterance)) {
            VoiceConfirmationMatcher.Result.CONFIRM -> true
            VoiceConfirmationMatcher.Result.CANCEL -> false
            VoiceConfirmationMatcher.Result.UNKNOWN -> return Decision.AWAIT_CONFIRMATION
        }
        val result = session.consume(request, expected.identity() ?: return Decision.DENY, approved)
        return if (result == Authorization.ALLOW) Decision.ALLOW else Decision.DENY
    }

    @Synchronized
    fun clear() = session.clear()

    companion object {
        val DEFAULT_CONFIRM = VoiceConfirmationMatcher.CONFIRM_PHRASES
        val DEFAULT_CANCEL = VoiceConfirmationMatcher.CANCEL_PHRASES
    }
}
