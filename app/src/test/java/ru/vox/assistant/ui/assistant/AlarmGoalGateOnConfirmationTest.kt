package ru.vox.assistant.ui.assistant

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.core.agent.BuiltinTools
import ru.vox.feature.a11y.AlarmGoalTurnGate
import ru.vox.feature.a11y.AlarmGoalVerifier
import ru.vox.feature.a11y.ScreenDistiller
import ru.vox.feature.a11y.ToggleFlapGuard

/**
 * Confirmation replies re-arm Plan and run the alarm goal gate with the resumed
 * instruction. Cover a confirmed alarm-off (deletion/cancel) through the gate
 * end to end as far as unit tests allow — not only the shouldEvaluate predicate.
 */
class AlarmGoalGateOnConfirmationTest {

    @Test
    fun confirmedUnrelatedTool_gateDoesNotEvaluate() {
        assertFalse(
            AlarmGoalGatePolicy.shouldEvaluate(
                toolsUsed = listOf(BuiltinTools.FORGET_FACT),
                proposedReply = "Готово: forgot:жена",
            ),
        )
    }

    @Test
    fun alarmMutation_gateEvaluates() {
        assertTrue(
            AlarmGoalGatePolicy.shouldEvaluate(
                toolsUsed = listOf(BuiltinTools.SET_ALARM, BuiltinTools.UI_ACTION),
                proposedReply = "Будильник на 7:00.",
            ),
        )
    }

    @Test
    fun confirmedAlarmOff_throughTurnGate_marksCompleted() = runBlocking {
        val toolsUsed = listOf(BuiltinTools.UI_ACTION)
        val proposedReply = "Выключил будильник на 12:00"
        assertTrue(AlarmGoalGatePolicy.shouldEvaluate(toolsUsed, proposedReply))

        val clock = FakeClock(alarmRow(time = "12:00", checked = true))
        val decision = AlarmGoalTurnGate.run(
            goals = listOf(AlarmGoalVerifier.Goal("12:00", desiredChecked = false)),
            device = clock,
            guard = ToggleFlapGuard(),
        )
        assertTrue(decision.markCompleted)
        assertEquals(1, clock.clicks.size)
        val proposedMarkCompleted = true
        assertTrue(proposedMarkCompleted && decision.markCompleted)
        assertTrue(decision.spokenOverride!!.contains("12:00"))
    }

    @Test
    fun confirmedAlarmOff_gateFailsWhenToggleStuck() = runBlocking {
        val toolsUsed = listOf(BuiltinTools.UI_ACTION)
        assertTrue(
            AlarmGoalGatePolicy.shouldEvaluate(toolsUsed, "Выключил будильник на 12:00"),
        )
        val clock = FakeClock(alarmRow(time = "12:00", checked = true), flips = false)
        val decision = AlarmGoalTurnGate.run(
            goals = listOf(AlarmGoalVerifier.Goal("12:00", desiredChecked = false)),
            device = clock,
            guard = ToggleFlapGuard(),
        )
        assertFalse(decision.markCompleted)
        assertFalse(true && decision.markCompleted)
    }

    private fun alarmRow(time: String, checked: Boolean): List<ScreenDistiller.DistilledNode> =
        listOf(
            ScreenDistiller.DistilledNode(
                id = 1,
                text = time,
                cls = "TextView",
                clickable = false,
                row = "$time | Однократно",
            ),
            ScreenDistiller.DistilledNode(
                id = 2,
                text = if (checked) "Включено" else "Отключено",
                cls = "Switch",
                clickable = true,
                checked = checked,
                row = "$time | Однократно",
            ),
        )

    private class FakeClock(
        var nodes: List<ScreenDistiller.DistilledNode>,
        var clockOpen: Boolean = true,
        val flips: Boolean = true,
    ) : AlarmGoalTurnGate.Device {
        val clicks = mutableListOf<String>()
        override suspend fun read() = if (clockOpen) nodes else emptyList()
        override suspend fun isClockForeground() = clockOpen
        override suspend fun openAlarmList(): Boolean {
            clockOpen = true
            return true
        }
        override suspend fun scroll(down: Boolean): Boolean = true
        override suspend fun click(node: ScreenDistiller.DistilledNode, label: String): Boolean {
            clicks += label
            if (flips) {
                nodes = nodes.map {
                    if (it.id == node.id && it.checked != null) {
                        it.copy(checked = !it.checked!!)
                    } else {
                        it
                    }
                }
            }
            return true
        }
        override suspend fun settle() {}
    }
}
