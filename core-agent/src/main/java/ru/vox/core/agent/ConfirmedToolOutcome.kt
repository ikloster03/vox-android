package ru.vox.core.agent

import ru.vox.core.agent.AgentOrchestrator.TurnResult

internal class ConfirmedToolOutcome(
    private val failureLedger: TurnFailureLedger,
    private val locale: () -> AgentLocale,
) {
    operator fun invoke(toolName: String, result: ToolResult): TurnResult {
        val logged = result.toLog()
        val outcome = when (result) {
            is ToolResult.Ok, is ToolResult.GoalAchieved -> {
                val incomplete = result is ToolResult.Ok &&
                    CallActionHeuristics.toolOutputNeedsFollowup(result.output)
                if (incomplete || failureLedger.hasUnresolved()) {
                    AgentTurnOutcome.Failed
                } else {
                    AgentTurnOutcome.Completed
                }
            }
            is ToolResult.Err -> AgentTurnOutcome.Failed
            is ToolResult.NeedsConfirmation, is ToolResult.NeedsClarification ->
                AgentTurnOutcome.NeedsInput
        }
        val completed = outcome == AgentTurnOutcome.Completed
        return TurnResult(
            assistantText = formatConfirmedToolResult(result),
            toolOutputs = listOf(logged),
            toolSummary = planSafeSummary(toolName, result, logged),
            toolsUsed = listOf(toolName),
            voiceCallHandoff = completed &&
                result is ToolResult.Ok &&
                CallContactHandoffPolicy.isTerminalSuccess(toolName, result),
            error = (result as? ToolResult.Err)?.message,
            awaitingConfirmation = result is ToolResult.NeedsConfirmation,
            confirmationSummary = (result as? ToolResult.NeedsConfirmation)?.summary,
            awaitingClarification = result is ToolResult.NeedsClarification,
            recordActionMemory = completed,
            outcome = outcome,
        )
    }

    private fun formatConfirmedToolResult(result: ToolResult): String = when (result) {
        is ToolResult.Ok -> {
            if (CallActionHeuristics.toolOutputNeedsFollowup(result.output)) {
                // Do not prefix incomplete automation with «Готово:» / “Done:”.
                result.output
            } else {
                AgentUserCopy.doneWith(locale(), result.output)
            }
        }
        is ToolResult.Err -> AgentUserCopy.errorWith(locale(), result.message)
        is ToolResult.NeedsConfirmation -> result.summary
        is ToolResult.NeedsClarification -> result.question
        is ToolResult.GoalAchieved -> AgentUserCopy.doneWith(locale(), result.summary)
    }
}

internal val PLAN_LOOKUP_TOOLS = setOf(
    BuiltinTools.LIST_PLAN_TASKS,
    BuiltinTools.EDIT_PLAN_TASK,
    BuiltinTools.DELETE_PLAN_TASK,
    BuiltinTools.RESUME_PLAN_TASK,
)

internal fun ToolResult.toLog(): String = when (this) {
    is ToolResult.Ok -> output
    is ToolResult.Err -> "error: $message"
    is ToolResult.NeedsConfirmation -> "needs_confirmation: $summary"
    is ToolResult.NeedsClarification -> clarificationLog(this)
    is ToolResult.GoalAchieved -> summary
}

internal fun clarificationLog(
    result: ToolResult.NeedsClarification,
    toolName: String? = null,
): String {
    if (toolName in PLAN_LOOKUP_TOOLS || result.choiceIds.isNotEmpty()) {
        return "needs_clarification kind=plan count=${result.choiceIds.size}"
    }
    return "needs_clarification"
}

internal fun planSafeSummary(toolName: String, result: ToolResult, logged: String): String {
    if (toolName !in PLAN_LOOKUP_TOOLS) return "$toolName: $logged"
    val kind = when (result) {
        is ToolResult.NeedsClarification -> "clarify"
        is ToolResult.Err -> "err"
        is ToolResult.Ok -> "ok"
        else -> "result"
    }
    val count = (result as? ToolResult.NeedsClarification)?.choiceIds?.size ?: 0
    return "$toolName kind=$kind count=$count"
}
