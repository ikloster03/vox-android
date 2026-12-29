package ru.vox.feature.a11y

/**
 * Pure Alarm-list goal verification: target row exists with expected checked
 * state. Honest partial messages never claim success on mismatch.
 */
object AlarmGoalVerifier {

    data class Goal(
        val timeHhMm: String,
        val desiredChecked: Boolean,
        /** When true, «отмени этот» resolved from prior task context. */
        val fromPreviousContext: Boolean = false,
    )

    data class RowState(
        val timeHhMm: String,
        val checked: Boolean?,
        val row: String?,
        val nodeId: Int?,
    )

    data class Verification(
        val goal: Goal,
        val found: Boolean,
        val checked: Boolean?,
        val passed: Boolean,
        val honestMessage: String,
        val row: String? = null,
        val nodeId: Int? = null,
    )

    data class BatchResult(
        val goals: List<Goal>,
        val results: List<Verification>,
    ) {
        val allPassed: Boolean get() = results.isNotEmpty() && results.all { it.passed }
        val honestSummary: String
            get() = results.joinToString("; ") { it.honestMessage }
    }

    fun findAlarmRow(
        nodes: List<ScreenDistiller.DistilledNode>,
        timeHhMm: String,
    ): RowState? {
        val needle = ToggleSetPolicy.normalizeTime(timeHhMm) ?: return null
        val toggle = ToggleSetPolicy.findToggleForTime(nodes, needle)
        if (toggle != null) {
            return RowState(
                timeHhMm = needle,
                checked = ToggleSetPolicy.resolveChecked(toggle),
                row = toggle.row,
                nodeId = toggle.id,
            )
        }
        // Fallback: a text node with the time (row may lack a distilled toggle).
        val textNode = nodes.firstOrNull { ToggleSetPolicy.extractTime(it.text) == needle }
            ?: nodes.firstOrNull { ToggleSetPolicy.extractTime(it.row) == needle }
            ?: return null
        val nearbyToggle = nodes
            .filter { ToggleSetPolicy.isToggleLike(it) }
            .minByOrNull { peer ->
                val dy = kotlin.math.abs((peer.top ?: 0) - (textNode.top ?: 0))
                dy
            }
            ?.takeIf { peer ->
                val dy = kotlin.math.abs((peer.top ?: 0) - (textNode.top ?: 0))
                dy <= 120
            }
        return RowState(
            timeHhMm = needle,
            checked = ToggleSetPolicy.resolveChecked(nearbyToggle),
            row = nearbyToggle?.row ?: textNode.row ?: textNode.text,
            nodeId = nearbyToggle?.id ?: textNode.id,
        )
    }

    fun verify(
        nodes: List<ScreenDistiller.DistilledNode>,
        goal: Goal,
    ): Verification {
        val time = ToggleSetPolicy.normalizeTime(goal.timeHhMm)
            ?: return Verification(
                goal = goal,
                found = false,
                checked = null,
                passed = false,
                honestMessage = "Некорректное время будильника",
            )
        val row = findAlarmRow(nodes, time)
        if (row == null) {
            return Verification(
                goal = goal.copy(timeHhMm = time),
                found = false,
                checked = null,
                passed = false,
                honestMessage = "Будильник на $time не найден в списке",
            )
        }
        val checked = row.checked
        if (checked == null) {
            return Verification(
                goal = goal.copy(timeHhMm = time),
                found = true,
                checked = null,
                passed = false,
                honestMessage = "Будильник на $time есть, но состояние переключателя неизвестно",
                row = row.row,
                nodeId = row.nodeId,
            )
        }
        val passed = checked == goal.desiredChecked
        val honest = when {
            passed && goal.desiredChecked -> "Будильник на $time включён"
            passed && !goal.desiredChecked -> "Будильник на $time выключен"
            !goal.desiredChecked && checked ->
                "Будильник на $time всё ещё включён"
            else -> "Будильник на $time есть, но выключен"
        }
        return Verification(
            goal = goal.copy(timeHhMm = time),
            found = true,
            checked = checked,
            passed = passed,
            honestMessage = honest,
            row = row.row,
            nodeId = row.nodeId,
        )
    }

    fun verifyAll(
        nodes: List<ScreenDistiller.DistilledNode>,
        goals: List<Goal>,
    ): BatchResult {
        val results = goals.map { verify(nodes, it) }
        return BatchResult(goals = goals, results = results)
    }
}
