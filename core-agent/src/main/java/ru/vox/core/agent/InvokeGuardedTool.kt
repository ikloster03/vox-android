package ru.vox.core.agent

internal sealed interface Invocation {
    data object AwaitConfirmation : Invocation
    data object Denied : Invocation
    data class Executed(val result: ToolResult) : Invocation
}

internal data class InvocationContext(
    val screenJson: String?,
    val latestScreen: () -> String?,
    val userText: String?,
    val usedUiAction: Boolean,
    val visionCallsThisTurn: Int,
)

internal class InvokeGuardedTool(
    private val guard: ConfirmationGuard,
    private val progressTracker: TaskProgressTracker,
    private val visionFallbackEnabledProvider: () -> Boolean,
) {
    suspend operator fun invoke(
        tool: AgentTool,
        arguments: String,
        summary: String,
        context: InvocationContext,
    ): Invocation {
        when (guard.beforeExecute(tool, arguments, summary)) {
            ConfirmationGuard.Decision.AWAIT_CONFIRMATION -> return Invocation.AwaitConfirmation
            ConfirmationGuard.Decision.DENY -> return Invocation.Denied
            ConfirmationGuard.Decision.ALLOW -> Unit
        }
        val result = if (tool.name == BuiltinTools.UPDATE_PROGRESS) {
            applyUpdateProgress(arguments)
        } else {
            val latestRead = context.latestScreen() ?: context.screenJson
            val extras = buildMap {
                put("vision_calls_this_turn", context.visionCallsThisTurn.toString())
                put(
                    "vision_enabled",
                    visionFallbackEnabledProvider().toString(),
                )
                latestRead?.let { put("latest_read_screen", it) }
                context.userText?.takeIf { it.isNotBlank() }?.let { put("user_text", it) }
                put(
                    "stall_recovery_hint",
                    (
                        context.usedUiAction &&
                            VisionFallbackGate.isSparseScreen(latestRead)
                        )
                        .toString(),
                )
            }
            tool.execute(
                arguments,
                ToolContext(screenJson = context.screenJson, extras = extras),
            )
        }
        return Invocation.Executed(result)
    }

    private fun applyUpdateProgress(argsJson: String): ToolResult {
        val goal = Args.string(argsJson, "goal")
        val criteria = Args.string(argsJson, "completion_criteria")
            ?: Args.string(argsJson, "criteria")
        val done = Args.string(argsJson, "done_step")
            ?: Args.string(argsJson, "done")
        val remaining = Args.string(argsJson, "remaining")
            ?: Args.string(argsJson, "remaining_hint")
        val current = Args.string(argsJson, "current_step")
            ?: Args.string(argsJson, "current")
        val state = progressTracker.update(
            goal = goal,
            completionCriteria = criteria,
            doneStep = done,
            remainingHint = remaining,
            currentStep = current,
        )
        return ToolResult.Ok(
            "progress ok; goal=${state.goal.ifBlank { "-" }}; " +
                "criteria=${state.completionCriteria.ifBlank { "-" }}; " +
                "done=${state.doneSteps.size}",
        )
    }
}
