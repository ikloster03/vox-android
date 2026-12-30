package ru.vox.core.agent

/**
 * Tracks unresolved tool failures for one agent run (including step-budget
 * continuation). Passive tools never clear a failure. A later success clears
 * only the same action, or a verified recovery of the same UI goal.
 */
class TurnFailureLedger {
    private val unresolved = linkedMapOf<String, String>()

    fun recordUnknownTool(name: String) {
        unresolved[unknownKey(name)] = "unknown:$name"
    }

    fun recordDenied(toolName: String) {
        unresolved[deniedKey(toolName)] = "denied:$toolName"
    }

    fun record(toolName: String, result: ToolResult) {
        when (result) {
            is ToolResult.Err -> unresolved[actionKey(toolName)] = "err:${result.message}"
            is ToolResult.Ok -> {
                if (isIncomplete(result.output)) {
                    unresolved[actionKey(toolName)] = "incomplete:${result.output}"
                } else if (isPassive(toolName)) {
                    // Passive success never clears another action's failure.
                } else {
                    unresolved.remove(actionKey(toolName))
                    if (toolName == BuiltinTools.UI_ACTION) {
                        unresolved.remove(actionKey(BuiltinTools.UI_ACTION))
                    }
                }
            }
            is ToolResult.NeedsConfirmation,
            is ToolResult.NeedsClarification,
            -> Unit
        }
    }

    fun hasUnresolved(): Boolean = unresolved.isNotEmpty()

    fun snapshot(): Map<String, String> = unresolved.toMap()

    fun restore(entries: Map<String, String>) {
        unresolved.clear()
        unresolved.putAll(entries)
    }

    fun clear() {
        unresolved.clear()
    }

    companion object {
        private val PASSIVE = setOf(
            BuiltinTools.READ_SCREEN,
            BuiltinTools.WAIT_FOR,
            BuiltinTools.UPDATE_PROGRESS,
            BuiltinTools.ANALYZE_SCREEN_VISION,
            BuiltinTools.GET_LAST_ACTION,
            BuiltinTools.LIST_PLAN_TASKS,
            BuiltinTools.GET_CURRENT_TIME,
            BuiltinTools.GET_WEATHER,
        )

        fun isPassive(toolName: String): Boolean = toolName in PASSIVE

        fun isIncomplete(output: String): Boolean =
            CallActionHeuristics.toolOutputNeedsFollowup(output)

        private fun actionKey(toolName: String): String = "action:$toolName"
        private fun unknownKey(name: String): String = "unknown:$name"
        private fun deniedKey(toolName: String): String = "denied:$toolName"
    }
}
