package ru.vox.core.agent

/**
 * Single explicit result of one agent turn.
 *
 * Consumers MUST switch on this value exhaustively. Never infer success from a
 * null [AgentOrchestrator.TurnResult.error], from [AgentOrchestrator.TurnResult.recordActionMemory],
 * or from assistant wording. An unknown / unverified outcome must never count as success.
 */
sealed class AgentTurnOutcome {
    /** Goal verified or an informational answer finished normally. */
    data object Completed : AgentTurnOutcome()

    /** Waiting for confirmation or clarification — neither completed nor failed. */
    data object NeedsInput : AgentTurnOutcome()

    /** User rejected a pending action — no tool run; Plan must not be completed. */
    data object Rejected : AgentTurnOutcome()

    /** Tool error or goal cannot be verified — recoverable; no completion / recipe. */
    data object Failed : AgentTurnOutcome()

    /** Stall detector stopped the loop before the goal was met. */
    data object Stalled : AgentTurnOutcome()

    /** Step budget exhausted — ask whether to continue. */
    data object Exhausted : AgentTurnOutcome()

    /** Plan / overlay may mark the task COMPLETED only for [Completed]. */
    val marksPlanCompleted: Boolean
        get() = this is Completed

    /** Successful ActionMemory recipes may persist only for [Completed]. */
    val allowsRecipePersist: Boolean
        get() = this is Completed

    /** Explorer / UI “last turn failed” bit — anything that is not success or wait. */
    val reportsAsFailure: Boolean
        get() = when (this) {
            Completed, NeedsInput -> false
            Rejected, Failed, Stalled, Exhausted -> true
        }
}
