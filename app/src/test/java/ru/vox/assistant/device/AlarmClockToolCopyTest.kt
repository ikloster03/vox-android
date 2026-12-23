package ru.vox.assistant.device

import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.core.agent.AgentLocale

class AlarmClockToolCopyTest {

    @Test
    fun ruAndEn_confirmationMessagesContainStatusAndInstructions() {
        val ru = AlarmClockToolCopy.formatAlarmResult(
            locale = AgentLocale.RU,
            outcome = AlarmClockUiClassifier.Outcome.UI_CONFIRMATION_REQUIRED,
            hour = 16,
            minute = 30,
            packageName = "com.android.deskclock",
            screenJson = """[{"id":1,"text":"Новый будильник"}]""",
            a11yActive = true,
        )
        assertTrue(ru.startsWith("status=${AlarmClockToolCopy.STATUS_UI_CONFIRMATION_REQUIRED}"))
        assertTrue(ru.contains("16:30"))
        assertTrue(ru.contains("НЕ сохранён"))
        assertTrue(ru.contains("read_screen"))
        assertTrue(ru.contains("screen_snapshot="))

        val en = AlarmClockToolCopy.formatAlarmResult(
            locale = AgentLocale.EN,
            outcome = AlarmClockUiClassifier.Outcome.UI_CONFIRMATION_REQUIRED,
            hour = 16,
            minute = 30,
            packageName = "com.android.deskclock",
            screenJson = """[{"id":1,"text":"New alarm"}]""",
            a11yActive = true,
        )
        assertTrue(en.contains(AlarmClockToolCopy.STATUS_UI_CONFIRMATION_REQUIRED))
        assertTrue(en.contains("NOT saved"))
        assertTrue(en.contains("read_screen"))
    }

    @Test
    fun noClockUi_enAndRu() {
        val ru = AlarmClockToolCopy.formatTimerResult(
            locale = AgentLocale.RU,
            outcome = AlarmClockUiClassifier.Outcome.NO_CLOCK_UI,
            lengthSeconds = 60,
            packageName = null,
            screenJson = "[]",
            a11yActive = true,
        )
        assertTrue(ru.contains(AlarmClockToolCopy.STATUS_NO_CLOCK_UI))
        assertTrue(ru.contains("без открытия UI"))

        val en = AlarmClockToolCopy.formatTimerResult(
            locale = AgentLocale.EN,
            outcome = AlarmClockUiClassifier.Outcome.NO_CLOCK_UI,
            lengthSeconds = 60,
            packageName = null,
            screenJson = "[]",
            a11yActive = true,
        )
        assertTrue(en.contains("without opening clock UI"))
    }
}
