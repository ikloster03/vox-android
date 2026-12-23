package ru.vox.assistant.device

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.core.agent.AgentLocale
import ru.vox.core.agent.ToolResult

class AlarmClockPostLaunchTest {

    @Test
    fun confirmationUi_returnsUiConfirmationRequiredWithSnapshot() = runBlocking {
        val snapshot =
            """[{"id":1,"text":"Новый будильник","packageName":"com.android.deskclock"},""" +
                """{"id":2,"text":"16:30"},{"id":3,"desc":"✓","clickable":true}]"""
        val result = AlarmClockPostLaunch.setAlarmVerified(
            hour = 16,
            minute = 30,
            locale = AgentLocale.RU,
            a11yActive = true,
            readScreen = {
                AlarmClockPostLaunch.ScreenRead("com.android.deskclock", snapshot)
            },
            waitMs = 100,
            pollMs = 20,
            launch = { AlarmClockActions.Result(ok = true, message = "launched") },
        )
        assertTrue(result is ToolResult.Ok)
        val text = (result as ToolResult.Ok).output
        assertTrue(text.contains(AlarmClockToolCopy.STATUS_UI_CONFIRMATION_REQUIRED))
        assertTrue(text.contains("НЕ сохранён") || text.contains("ещё НЕ"))
        assertTrue(text.contains("screen_snapshot="))
        assertTrue(text.contains("Новый будильник"))
        assertFalse(text.contains("Будильник на 16:30 поставлен"))
    }

    @Test
    fun noClockUi_returnsSilentSkipStatus() = runBlocking {
        val result = AlarmClockPostLaunch.setAlarmVerified(
            hour = 7,
            minute = 5,
            locale = AgentLocale.EN,
            a11yActive = true,
            readScreen = {
                AlarmClockPostLaunch.ScreenRead(
                    "com.android.chrome",
                    """[{"id":1,"text":"Chrome"}]""",
                )
            },
            waitMs = 80,
            pollMs = 20,
            launch = { AlarmClockActions.Result(ok = true, message = "launched") },
        )
        val text = (result as ToolResult.Ok).output
        assertTrue(text.contains(AlarmClockToolCopy.STATUS_NO_CLOCK_UI))
        assertTrue(text.contains("without opening clock UI") || text.contains("EXTRA_SKIP_UI"))
        assertFalse(text.contains(AlarmClockToolCopy.STATUS_UI_CONFIRMATION_REQUIRED))
    }

    @Test
    fun a11yInactive_doesNotClaimSaved() = runBlocking {
        val result = AlarmClockPostLaunch.setTimerVerified(
            lengthSeconds = 300,
            locale = AgentLocale.RU,
            a11yActive = false,
            readScreen = { AlarmClockPostLaunch.ScreenRead(null, "[]") },
            launch = { AlarmClockActions.Result(ok = true, message = "launched") },
        )
        val text = (result as ToolResult.Ok).output
        assertTrue(text.contains(AlarmClockToolCopy.STATUS_A11Y_UNAVAILABLE))
        assertTrue(text.contains("Accessibility"))
    }

    @Test
    fun launchFailure_returnsErr() = runBlocking {
        val result = AlarmClockPostLaunch.setAlarmVerified(
            hour = 1,
            minute = 0,
            locale = AgentLocale.RU,
            a11yActive = true,
            readScreen = { AlarmClockPostLaunch.ScreenRead(null, "[]") },
            launch = { AlarmClockActions.Result(ok = false, message = "нет часов") },
        )
        assertTrue(result is ToolResult.Err)
        assertEquals("нет часов", (result as ToolResult.Err).message)
    }
}
