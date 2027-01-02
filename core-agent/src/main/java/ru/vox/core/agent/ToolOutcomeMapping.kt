package ru.vox.core.agent

import vox.domain.ToolOutcome

internal val ToolResult.outcome: ToolOutcome
    get() = when (this) {
        is ToolResult.Ok -> ToolOutcome.OK
        is ToolResult.Err -> ToolOutcome.ERROR
        is ToolResult.NeedsConfirmation -> ToolOutcome.CONFIRMATION
        is ToolResult.NeedsClarification -> ToolOutcome.CLARIFICATION
        is ToolResult.GoalAchieved -> ToolOutcome.GOAL_ACHIEVED
    }
