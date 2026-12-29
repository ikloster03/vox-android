package ru.vox.feature.a11y

/**
 * End-of-turn gate: when the user instruction is an alarm goal, override false
 * success with an honest verification summary derived from the Alarm list.
 */
object AlarmGoalTurnGate {

    data class Decision(
        val applicable: Boolean,
        val goals: List<AlarmGoalVerifier.Goal>,
        val verification: AlarmGoalVerifier.BatchResult?,
        val markCompleted: Boolean,
        val spokenOverride: String?,
        /** Goals that failed and can be fixed once via set_toggle. */
        val retryGoals: List<AlarmGoalVerifier.Goal>,
    )

    fun evaluate(
        instruction: String,
        previousAlarmTime: String?,
        nodes: List<ScreenDistiller.DistilledNode>,
        proposedMarkCompleted: Boolean,
        proposedSpeech: String?,
    ): Decision {
        val goals = AlarmGoalParser.parse(instruction, previousAlarmTime)
        if (goals.isEmpty()) {
            return Decision(
                applicable = false,
                goals = emptyList(),
                verification = null,
                markCompleted = proposedMarkCompleted,
                spokenOverride = null,
                retryGoals = emptyList(),
            )
        }
        val batch = AlarmGoalVerifier.verifyAll(nodes, goals)
        if (batch.allPassed) {
            return Decision(
                applicable = true,
                goals = goals,
                verification = batch,
                markCompleted = proposedMarkCompleted,
                spokenOverride = batch.honestSummary,
                retryGoals = emptyList(),
            )
        }
        val retry = batch.results
            .filter { !it.passed && it.found && it.checked != null }
            .map { it.goal }
        return Decision(
            applicable = true,
            goals = goals,
            verification = batch,
            markCompleted = false,
            spokenOverride = batch.honestSummary,
            retryGoals = retry,
        )
    }
}
