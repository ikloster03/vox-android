package ru.vox.core.agent

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test

class CallContactHandoffPolicyTest {

    @Test
    fun okCallContactIsTerminal() {
        val result = ToolResult.Ok("Звоню: Жена ❤️ (+79644260212).")
        assertTrue(CallContactHandoffPolicy.isTerminalSuccess(BuiltinTools.CALL_CONTACT, result))
        assertEquals(
            "Звоню: Жена ❤️ (+79644260212).",
            CallContactHandoffPolicy.confirmationText(result),
        )
    }

    @Test
    fun okDialFallbackIsTerminal() {
        val result = ToolResult.Ok(
            "Открыл набор номера: Жена (+79644260212). " +
                "Разрешите «Телефон» в Настройке Vox для мгновенного звонка.",
        )
        assertTrue(CallContactHandoffPolicy.isTerminalSuccess(BuiltinTools.CALL_CONTACT, result))
    }

    @Test
    fun errCallContactIsNotTerminal() {
        val missing = ToolResult.Err("Нет доступа к контактам. Разрешите «Контакты» в разделе Настройка Vox.")
        val notFound = ToolResult.Err("Контакт «жена» не найден.")
        val dialFail = ToolResult.Err("Не удалось начать звонок: SecurityException")
        assertFalse(CallContactHandoffPolicy.isTerminalSuccess(BuiltinTools.CALL_CONTACT, missing))
        assertFalse(CallContactHandoffPolicy.isTerminalSuccess(BuiltinTools.CALL_CONTACT, notFound))
        assertFalse(CallContactHandoffPolicy.isTerminalSuccess(BuiltinTools.CALL_CONTACT, dialFail))
        assertNull(CallContactHandoffPolicy.confirmationText(missing))
    }

    @Test
    fun otherToolsNeverTerminalEvenWhenOk() {
        assertFalse(
            CallContactHandoffPolicy.isTerminalSuccess(
                BuiltinTools.CALL_TELEGRAM,
                ToolResult.Ok("Звоню в Telegram: Жена."),
            ),
        )
        assertFalse(
            CallContactHandoffPolicy.isTerminalSuccess(
                BuiltinTools.OPEN_APP,
                ToolResult.Ok("Открыто: com.android.deskclock"),
            ),
        )
        assertFalse(
            CallContactHandoffPolicy.isTerminalSuccess(
                BuiltinTools.GET_WEATHER,
                ToolResult.Ok("Погода: ясно"),
            ),
        )
    }
}
