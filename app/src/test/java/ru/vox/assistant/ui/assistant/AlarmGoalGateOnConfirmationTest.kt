package ru.vox.assistant.ui.assistant

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.core.agent.BuiltinTools

/**
 * Confirmation replies re-arm Plan and run the alarm goal gate with the resumed
 * instruction. A successful confirmed deletion must not be turned into Failed
 * just because the gate now runs on that resume path.
 */
class AlarmGoalGateOnConfirmationTest {

    @Test
    fun confirmedDeletion_gateDoesNotEvaluate() {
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
}
