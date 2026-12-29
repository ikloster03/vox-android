package ru.vox.feature.a11y

/**
 * End-of-turn gate: when the user instruction is an alarm goal, override the
 * model's reply with a verification summary derived from the Alarm list.
 */
object AlarmGoalTurnGate {

    const val MAX_SCROLLS_PER_DIRECTION = 6

    data class Decision(
        val applicable: Boolean,
        val goals: List<AlarmGoalVerifier.Goal>,
        val verification: AlarmGoalVerifier.BatchResult?,
        val markCompleted: Boolean,
        val spokenOverride: String?,
        /** Goals that failed and can be fixed once via set_toggle. */
        val retryGoals: List<AlarmGoalVerifier.Goal>,
    )

    interface Device {
        suspend fun read(): List<ScreenDistiller.DistilledNode>
        suspend fun isClockForeground(): Boolean
        /** Brings up the system Clock alarm list. */
        suspend fun openAlarmList(): Boolean
        suspend fun scroll(down: Boolean): Boolean
        suspend fun click(node: ScreenDistiller.DistilledNode, label: String): Boolean
        suspend fun settle()
        fun shouldAbort(): Boolean = false
        fun occludingWindows(): List<ClickOcclusionPolicy.Bounds> = emptyList()
        fun log(line: String) {}
    }

    fun evaluate(
        instruction: String,
        previousAlarmTime: String?,
        nodes: List<ScreenDistiller.DistilledNode>,
        proposedMarkCompleted: Boolean,
        proposedSpeech: String?,
        localeRu: Boolean = true,
    ): Decision {
        val goals = AlarmGoalParser.parse(instruction, previousAlarmTime)
        if (goals.isEmpty()) {
            return Decision(false, emptyList(), null, proposedMarkCompleted, null, emptyList())
        }
        return decide(AlarmGoalVerifier.verifyAll(nodes, goals, localeRu), proposedMarkCompleted)
    }

    private fun decide(batch: AlarmGoalVerifier.BatchResult, proposedMarkCompleted: Boolean): Decision {
        val retry = batch.results
            .filter { !it.passed && it.found && it.checked != null && !it.ambiguous }
            .map { it.goal }
        return Decision(
            applicable = true,
            goals = batch.goals,
            verification = batch,
            markCompleted = batch.allPassed && proposedMarkCompleted,
            spokenOverride = batch.honestSummary,
            retryGoals = retry,
        )
    }

    /**
     * Verifies every goal on the Alarm list, scrolling when a row is off-screen,
     * and makes at most one idempotent recovery flip per failed goal.
     */
    suspend fun run(
        goals: List<AlarmGoalVerifier.Goal>,
        device: Device,
        guard: ToggleFlapGuard,
        localeRu: Boolean = true,
    ): Decision {
        if (!ensureAlarmList(device)) {
            val results = goals.map { goal ->
                AlarmGoalVerifier.Verification(
                    goal = goal,
                    found = false,
                    checked = null,
                    passed = false,
                    honestMessage = if (localeRu) {
                        "Не удалось проверить будильник на ${goal.timeHhMm} в списке будильников"
                    } else {
                        "Could not verify the ${goal.timeHhMm} alarm in the alarm list"
                    },
                )
            }
            device.log("alarm goal verify: alarm list unavailable")
            return decide(AlarmGoalVerifier.BatchResult(goals, results), true)
        }
        val results = mutableListOf<AlarmGoalVerifier.Verification>()
        for (goal in goals) {
            var nodes = locate(goal, device)
            var result = AlarmGoalVerifier.verify(nodes, goal, localeRu)
            if (!result.passed && result.found && result.checked != null && !result.ambiguous &&
                !device.shouldAbort()
            ) {
                val target = revealSwitch(nodes, result.nodeId, device)
                if (target != null) {
                    val label = ClickTargetLabelPolicy.overlayAndSpeechLabel(target, goal.desiredChecked, localeRu)
                    ToggleSetPolicy.execute(
                        target = target,
                        desired = goal.desiredChecked,
                        guard = guard,
                        read = { device.read() },
                        click = { device.click(it, label) },
                        settle = { device.settle() },
                        localeRu = localeRu,
                        allowRecoveryFlip = true,
                        log = { device.log(it) },
                    )
                    nodes = locate(goal, device)
                    result = AlarmGoalVerifier.verify(nodes, goal, localeRu)
                }
            }
            device.log(
                "alarm goal verify time=${goal.timeHhMm} desired=${goal.desiredChecked} " +
                    "found=${result.found} checked=${result.checked} passed=${result.passed}",
            )
            results += result
        }
        return decide(AlarmGoalVerifier.BatchResult(goals, results), true)
    }

    private suspend fun ensureAlarmList(device: Device): Boolean {
        var nodes = device.read()
        if (!device.isClockForeground()) {
            if (device.shouldAbort() || !device.openAlarmList()) return false
            device.settle()
            nodes = device.read()
            if (!device.isClockForeground()) return false
        }
        if (AlarmGoalVerifier.looksLikeAlarmList(nodes)) return true
        val tab = AlarmGoalVerifier.alarmTab(nodes)
        if (tab != null && !device.shouldAbort()) {
            device.click(tab, tab.text ?: tab.desc ?: "Будильник")
            device.settle()
            nodes = device.read()
            if (AlarmGoalVerifier.looksLikeAlarmList(nodes)) return true
        }
        if (device.shouldAbort() || !device.openAlarmList()) return false
        device.settle()
        nodes = device.read()
        return device.isClockForeground() && AlarmGoalVerifier.looksLikeAlarmList(nodes)
    }

    private suspend fun locate(
        goal: AlarmGoalVerifier.Goal,
        device: Device,
    ): List<ScreenDistiller.DistilledNode> {
        var nodes = device.read()
        if (hasRow(nodes, goal)) return nodes
        val visible = nodes.filter { ToggleSetPolicy.isToggleLike(it) }
            .mapNotNull { ToggleSetPolicy.timeOf(it) }
        val firstDown = visible.isEmpty() || goal.timeHhMm > visible.max()
        for ((pass, down) in listOf(firstDown, !firstDown).withIndex()) {
            val budget = if (pass == 0) MAX_SCROLLS_PER_DIRECTION else MAX_SCROLLS_PER_DIRECTION * 2
            for (step in 0 until budget) {
                if (device.shouldAbort()) return nodes
                val before = signature(nodes)
                if (!device.scroll(down)) break
                device.settle()
                nodes = device.read()
                if (hasRow(nodes, goal)) return nodes
                if (signature(nodes) == before) break
            }
        }
        return nodes
    }

    private fun hasRow(nodes: List<ScreenDistiller.DistilledNode>, goal: AlarmGoalVerifier.Goal): Boolean =
        AlarmGoalVerifier.findAlarmRows(nodes, goal.timeHhMm, goal.subtitle).isNotEmpty()

    private fun signature(nodes: List<ScreenDistiller.DistilledNode>): String =
        nodes.joinToString("|") { "${it.text}:${it.top}" }

    private suspend fun revealSwitch(
        nodes: List<ScreenDistiller.DistilledNode>,
        nodeId: Int?,
        device: Device,
    ): ScreenDistiller.DistilledNode? {
        val target = nodes.firstOrNull { it.id == nodeId } ?: return null
        if (ClickOcclusionPolicy.shouldRefuse(target, nodes, device.occludingWindows()) == null) return target
        if (!device.scroll(down = true)) return null
        device.settle()
        val after = device.read()
        val moved = ToggleSetPolicy.rematch(target, after) ?: return null
        return moved.takeIf { ClickOcclusionPolicy.shouldRefuse(it, after, device.occludingWindows()) == null }
    }
}
