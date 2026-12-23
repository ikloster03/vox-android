package ru.vox.assistant.device

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmClockActionsTest {

    @Test
    fun validateAlarmRejectsOutOfRange() {
        assertNotNull(AlarmClockActions.validateAlarm(25, 0))
        assertNotNull(AlarmClockActions.validateAlarm(-1, 0))
        assertNotNull(AlarmClockActions.validateAlarm(10, 60))
        assertNull(AlarmClockActions.validateAlarm(16, 30))
        assertNull(AlarmClockActions.validateAlarm(0, 0))
        assertNull(AlarmClockActions.validateAlarm(23, 59))
    }

    @Test
    fun validateTimerRejectsNonPositive() {
        assertNotNull(AlarmClockActions.validateTimer(0))
        assertNotNull(AlarmClockActions.validateTimer(-5))
        assertTrue(AlarmClockActions.validateTimer(0)!!.contains("0"))
        assertNull(AlarmClockActions.validateTimer(300))
    }
}
