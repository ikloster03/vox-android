package ru.vox.feature.a11y

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmGoalVerifierTest {

    @Test
    fun existsAndOn_passes() {
        val nodes = XiaomiClockAlarmListFixture.nodes()
        val result = AlarmGoalVerifier.verify(
            nodes,
            AlarmGoalVerifier.Goal("12:00", desiredChecked = true),
        )
        assertTrue(result.found)
        assertTrue(result.passed)
        assertEquals(true, result.checked)
        assertTrue(result.honestMessage.contains("12:00"))
        assertTrue(result.honestMessage.contains("включ"))
    }

    @Test
    fun existsAndOff_failsHonest() {
        val nodes = XiaomiClockAlarmListFixture.nodes()
        val result = AlarmGoalVerifier.verify(
            nodes,
            AlarmGoalVerifier.Goal("13:30", desiredChecked = true),
        )
        assertTrue(result.found)
        assertFalse(result.passed)
        assertEquals(false, result.checked)
        assertTrue(result.honestMessage.contains("13:30"))
        assertTrue(result.honestMessage.contains("выключен"))
    }

    @Test
    fun missing_fails() {
        val nodes = XiaomiClockAlarmListFixture.nodes()
        val result = AlarmGoalVerifier.verify(
            nodes,
            AlarmGoalVerifier.Goal("03:33", desiredChecked = true),
        )
        assertFalse(result.found)
        assertFalse(result.passed)
        assertTrue(result.honestMessage.contains("не найден"))
    }

    @Test
    fun cancelOff_passes() {
        val nodes = XiaomiClockAlarmListFixture.nodes()
        val result = AlarmGoalVerifier.verify(
            nodes,
            AlarmGoalVerifier.Goal("14:32", desiredChecked = false),
        )
        assertTrue(result.passed)
        assertTrue(result.honestMessage.contains("выключен"))
    }

    @Test
    fun turnGateOverridesFalseSuccess() {
        val nodes = XiaomiClockAlarmListFixture.nodes()
        val decision = AlarmGoalTurnGate.evaluate(
            instruction = "Отмени этот будильник и поставь будильник на 13 часов 30 минут",
            previousAlarmTime = "14:32",
            nodes = nodes,
            proposedMarkCompleted = true,
            proposedSpeech = "всё ок, будильник на 13:30 включён",
        )
        assertTrue(decision.applicable)
        assertFalse(decision.markCompleted)
        assertFalse(decision.verification!!.allPassed)
        assertTrue(decision.spokenOverride!!.contains("13:30"))
        assertTrue(decision.spokenOverride!!.contains("выключен"))
        assertTrue(decision.retryGoals.any { it.timeHhMm == "13:30" && it.desiredChecked })
    }

    @Test
    fun parserMixedCancelThisAndSet() {
        val goals = AlarmGoalParser.parse(
            "Отмени этот будильник и поставь будильник на 13 часов 30 минут",
            previousAlarmTime = "14:32",
        )
        assertEquals(2, goals.size)
        assertTrue(goals.any { it.timeHhMm == "14:32" && !it.desiredChecked && it.fromPreviousContext })
        assertTrue(goals.any { it.timeHhMm == "13:30" && it.desiredChecked })
    }

    @Test
    fun distilledFixtureExposesChecked() {
        val nodes = XiaomiClockAlarmListFixture.distilledViaSnapshots()
        val t1330 = nodes.first { it.row?.contains("13:30") == true && it.checked != null }
        assertEquals(false, t1330.checked)
        val t1200 = nodes.first { it.row?.contains("12:00") == true && it.checked != null }
        assertEquals(true, t1200.checked)
    }
}
