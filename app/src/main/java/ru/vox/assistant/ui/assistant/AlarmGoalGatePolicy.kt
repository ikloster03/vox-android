package ru.vox.assistant.ui.assistant

import ru.vox.core.agent.BuiltinTools

/**
 * Pure policy for whether [applyAlarmGoalGate] should evaluate alarm list
 * verification. Confirmation of unrelated tools (e.g. forget_fact) must not
 * enter the gate and accidentally mark the turn failed.
 */
object AlarmGoalGatePolicy {
    private val GATE_TOOLS = setOf(
        BuiltinTools.SET_ALARM,
        BuiltinTools.UI_ACTION,
        BuiltinTools.OPEN_APP,
        BuiltinTools.READ_SCREEN,
        "action_memory_replay",
    )

    fun shouldEvaluate(toolsUsed: List<String>, proposedReply: String): Boolean {
        val mutated = toolsUsed.any {
            it == BuiltinTools.SET_ALARM || it == BuiltinTools.UI_ACTION
        }
        return toolsUsed.any { it in GATE_TOOLS } &&
            (mutated || !proposedReply.trimEnd().endsWith("?"))
    }
}
