package ru.vox.feature.a11y

/**
 * Remembers the alarm actually set by the previous task so «отмени этот
 * будильник» resolves to that time, and tracks alarm actions of the current task.
 */
class AlarmSessionContext {
    @Volatile
    var previousAlarmTime: String? = null
        private set

    @Volatile
    private var goals: List<AlarmGoalVerifier.Goal> = emptyList()

    private var setAlarmTime: String? = null
    private var touchedTime: String? = null
    private var active = false

    @Synchronized
    fun beginTask(instruction: String) {
        goals = AlarmGoalParser.parse(instruction, previousAlarmTime)
        setAlarmTime = null
        touchedTime = null
        active = AlarmGoalParser.looksLikeAlarmRequest(instruction.lowercase())
    }

    @Synchronized
    fun noteSetAlarm(time: String) {
        setAlarmTime = ToggleSetPolicy.normalizeTime(time)
        active = true
    }

    @Synchronized
    fun noteTouched(time: String?) {
        val t = time?.let { ToggleSetPolicy.normalizeTime(it) } ?: return
        touchedTime = t
    }

    /** Goals for this task, corrected to the time actually passed to set_alarm. */
    @Synchronized
    fun currentGoals(): List<AlarmGoalVerifier.Goal> {
        val actual = setAlarmTime ?: return goals
        val enables = goals.filter { it.desiredChecked }
        return when {
            enables.any { it.timeHhMm == actual } -> goals
            enables.size == 1 -> goals.map { if (it.desiredChecked) it.copy(timeHhMm = actual) else it }
            enables.isEmpty() -> goals + AlarmGoalVerifier.Goal(actual, desiredChecked = true)
            else -> goals
        }
    }

    fun goalFor(time: String?): AlarmGoalVerifier.Goal? {
        val t = time?.let { ToggleSetPolicy.normalizeTime(it) } ?: return null
        return currentGoals().firstOrNull { it.timeHhMm == t }
    }

    @Synchronized
    fun finishTask(verification: AlarmGoalVerifier.BatchResult?) {
        if (!active) return
        val enabled = verification?.results
            ?.lastOrNull { it.goal.desiredChecked && it.found }
            ?.goal?.timeHhMm
        val disabled = verification?.results
            ?.filter { !it.goal.desiredChecked && it.passed }
            ?.map { it.goal.timeHhMm }
            .orEmpty()
        val candidate = enabled ?: setAlarmTime ?: touchedTime?.takeIf { t ->
            goals.none { it.timeHhMm == t && !it.desiredChecked }
        }
        when {
            candidate != null && candidate !in disabled -> previousAlarmTime = candidate
            previousAlarmTime in disabled -> previousAlarmTime = null
        }
        active = false
        goals = emptyList()
    }

    fun promptBlock(localeRu: Boolean): String? {
        val time = previousAlarmTime ?: return null
        return if (localeRu) {
            "Последний будильник, установленный предыдущей задачей: $time. " +
                "«Этот будильник» означает именно $time."
        } else {
            "Last alarm set by the previous task: $time. “This alarm” refers to $time."
        }
    }
}
