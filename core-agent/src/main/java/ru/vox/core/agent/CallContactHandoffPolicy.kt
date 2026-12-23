package ru.vox.core.agent

/**
 * Pure policy: a successful cellular [BuiltinTools.CALL_CONTACT] hands the
 * conversation off to the dialer — ReAct must not start another LLM round-trip,
 * and the voice session must suppress TTS / dismiss overlays.
 *
 * Failures ([ToolResult.Err]) stay non-terminal so the model can recover.
 */
object CallContactHandoffPolicy {

    fun isTerminalSuccess(toolName: String, result: ToolResult): Boolean =
        toolName == BuiltinTools.CALL_CONTACT && result is ToolResult.Ok

    fun confirmationText(result: ToolResult): String? =
        (result as? ToolResult.Ok)?.output?.takeIf { it.isNotBlank() }
}
