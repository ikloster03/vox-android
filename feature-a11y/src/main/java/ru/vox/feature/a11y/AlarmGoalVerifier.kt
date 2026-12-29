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
        val subtitle: String? = null,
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
        val ambiguous: Boolean = false,
    )

    data class BatchResult(
        val goals: List<Goal>,
        val results: List<Verification>,
    ) {
        val allPassed: Boolean get() = results.isNotEmpty() && results.all { it.passed }
        val honestSummary: String
            get() = results.joinToString(". ") { it.honestMessage }
    }

    fun findAlarmRows(
        nodes: List<ScreenDistiller.DistilledNode>,
        timeHhMm: String,
        subtitle: String? = null,
    ): List<RowState> {
        val needle = ToggleSetPolicy.normalizeTime(timeHhMm) ?: return emptyList()
        val toggles = ToggleSetPolicy.togglesForTime(nodes, needle, subtitle)
        if (toggles.isNotEmpty()) {
            return toggles.map {
                RowState(needle, ToggleSetPolicy.resolveChecked(it), it.row, it.id)
            }
        }
        if (subtitle != null) return emptyList()
        val textNode = nodes.firstOrNull {
            !ToggleSetPolicy.isToggleLike(it) && ToggleSetPolicy.extractTime(it.text) == needle
        } ?: return emptyList()
        return listOf(RowState(needle, null, textNode.row ?: textNode.text, textNode.id))
    }

    fun findAlarmRow(
        nodes: List<ScreenDistiller.DistilledNode>,
        timeHhMm: String,
    ): RowState? = findAlarmRows(nodes, timeHhMm).firstOrNull()

    fun verify(
        nodes: List<ScreenDistiller.DistilledNode>,
        goal: Goal,
        localeRu: Boolean = true,
    ): Verification {
        val time = ToggleSetPolicy.normalizeTime(goal.timeHhMm)
            ?: return Verification(
                goal, found = false, checked = null, passed = false,
                honestMessage = if (localeRu) "Некорректное время будильника" else "Invalid alarm time",
            )
        val g = goal.copy(timeHhMm = time)
        val rows = findAlarmRows(nodes, time, goal.subtitle)
        if (rows.isEmpty()) {
            return Verification(
                g, found = false, checked = null, passed = false,
                honestMessage = if (localeRu) "Будильник на $time не найден в списке" else "No $time alarm found in the list",
            )
        }
        // Several rows share the time: enabling is satisfied by any ON row;
        // disabling needs every matching row OFF.
        val row = if (g.desiredChecked) {
            rows.firstOrNull { it.checked == true } ?: rows.first()
        } else {
            rows.firstOrNull { it.checked == true } ?: rows.first()
        }
        val ambiguous = rows.size > 1
        val checked = row.checked
        if (checked == null) {
            return Verification(
                g, found = true, checked = null, passed = false,
                honestMessage = if (localeRu) {
                    "Будильник на $time есть, но состояние переключателя неизвестно"
                } else {
                    "The $time alarm exists, but its switch state is unknown"
                },
                row = row.row, nodeId = row.nodeId, ambiguous = ambiguous,
            )
        }
        val passed = checked == g.desiredChecked
        val honest = if (localeRu) {
            when {
                passed && g.desiredChecked -> "Будильник на $time включён"
                passed -> "Будильник на $time выключен"
                checked -> "Будильник на $time всё ещё включён"
                else -> "Будильник на $time есть, но выключен"
            }
        } else {
            when {
                passed && g.desiredChecked -> "The $time alarm is on"
                passed -> "The $time alarm is off"
                checked -> "The $time alarm is still on"
                else -> "The $time alarm exists but is off"
            }
        }
        return Verification(g, true, checked, passed, honest, row.row, row.nodeId, ambiguous)
    }

    fun verifyAll(
        nodes: List<ScreenDistiller.DistilledNode>,
        goals: List<Goal>,
        localeRu: Boolean = true,
    ): BatchResult = BatchResult(goals, goals.map { verify(nodes, it, localeRu) })

    /** True when the snapshot looks like the Clock alarm list. */
    fun looksLikeAlarmList(nodes: List<ScreenDistiller.DistilledNode>): Boolean {
        if (nodes.any { ToggleSetPolicy.isToggleLike(it) && ToggleSetPolicy.timeOf(it) != null }) return true
        val tab = alarmTab(nodes) ?: return false
        return tab.selected == true || tab.checked == true
    }

    fun alarmTab(nodes: List<ScreenDistiller.DistilledNode>): ScreenDistiller.DistilledNode? =
        nodes.firstOrNull { node ->
            ClickOcclusionPolicy.isNavigationTab(node) &&
                (node.text ?: node.desc).orEmpty().trim().lowercase() in ALARM_TAB_LABELS
        }

    /** An existing one-off alarm at [timeHhMm] that set_alarm should reuse. */
    fun existingOneOff(
        nodes: List<ScreenDistiller.DistilledNode>,
        timeHhMm: String,
        message: String?,
    ): ScreenDistiller.DistilledNode? {
        val label = message?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        return ToggleSetPolicy.togglesForTime(nodes, timeHhMm).firstOrNull { node ->
            val row = node.row.orEmpty().lowercase()
            ONE_OFF_MARKERS.any { row.contains(it) } && (label == null || row.contains(label))
        }
    }

    private val ALARM_TAB_LABELS = setOf("будильник", "будильники", "alarm", "alarms")
    private val ONE_OFF_MARKERS = listOf(
        "однократно", "один раз", "once", "one time", "one-time", "never", "никогда",
        "не повторять", "no repeat", "today", "tomorrow", "сегодня", "завтра",
    )
}
