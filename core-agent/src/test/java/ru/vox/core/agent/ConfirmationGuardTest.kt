package ru.vox.core.agent

import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfirmationGuardTest {

    private val safeTool = AgentTool(
        name = "read_screen",
        description = "read",
        sensitivity = ToolSensitivity.SAFE,
        parameters = buildJsonObject { },
        execute = { _, _ -> ToolResult.Ok("ok") },
    )

    private val sensitiveTool = AgentTool(
        name = "forget_fact",
        description = "delete fact",
        sensitivity = ToolSensitivity.SENSITIVE,
        parameters = buildJsonObject { },
        execute = { _, _ -> ToolResult.Ok("forgotten") },
    )

    @Test
    fun allowsSafeToolsImmediately() {
        val guard = ConfirmationGuard()
        val decision = guard.beforeExecute(safeTool, "{}", "read_screen")
        assertEquals(ConfirmationGuard.Decision.ALLOW, decision)
        assertNull(guard.pending)
    }

    @Test
    fun requiresConfirmationForSensitiveTools() {
        val guard = ConfirmationGuard()
        val decision = guard.beforeExecute(
            sensitiveTool,
            """{"chat":"Мама","text":"Привет"}""",
            "send",
        )
        assertEquals(ConfirmationGuard.Decision.AWAIT_CONFIRMATION, decision)
        assertEquals("forget_fact", guard.pending?.toolName)
    }

    @Test
    fun sendTelegramMessage_builtinIsSafe() {
        val send = BuiltinTools.defaultRegistry().get(BuiltinTools.SEND_TELEGRAM_MESSAGE)!!
        assertEquals(ToolSensitivity.SAFE, send.sensitivity)
        val guard = ConfirmationGuard()
        assertEquals(
            ConfirmationGuard.Decision.ALLOW,
            guard.beforeExecute(send, """{"chat":"Мама","text":"Привет"}""", "send"),
        )
        assertNull(guard.pending)
    }

    @Test
    fun confirmsWithDa() {
        val guard = ConfirmationGuard()
        guard.beforeExecute(sensitiveTool, "{}", "send")
        assertEquals(ConfirmationGuard.Decision.ALLOW, guard.onUserUtterance("да"))
        assertTrue(guard.consumePending() != null)
    }

    @Test
    fun confirmsWithPodtverzhdayu() {
        val guard = ConfirmationGuard()
        guard.beforeExecute(sensitiveTool, "{}", "send")
        assertEquals(ConfirmationGuard.Decision.ALLOW, guard.onUserUtterance("подтверждаю"))
        assertTrue(guard.consumePending() != null)
    }

    @Test
    fun cancelsWithOtmena() {
        val guard = ConfirmationGuard()
        guard.beforeExecute(sensitiveTool, "{}", "send")
        assertEquals(ConfirmationGuard.Decision.DENY, guard.onUserUtterance("отмена"))
        assertNull(guard.pending)
    }

    @Test
    fun callContactToolIsSafe() {
        val callTool = AgentTool(
            name = BuiltinTools.CALL_CONTACT,
            description = "call",
            sensitivity = ToolSensitivity.SAFE,
            parameters = buildJsonObject { },
            execute = { _, _ -> ToolResult.Ok("ok") },
        )
        val guard = ConfirmationGuard()
        assertEquals(
            ConfirmationGuard.Decision.ALLOW,
            guard.beforeExecute(callTool, """{"name_or_number":"мама"}""", "call"),
        )
        assertNull(guard.pending)
    }

    @Test
    fun callTelegramToolIsSafe() {
        val callTool = AgentTool(
            name = BuiltinTools.CALL_TELEGRAM,
            description = "tg call",
            sensitivity = ToolSensitivity.SAFE,
            parameters = buildJsonObject { },
            execute = { _, _ -> ToolResult.Ok("ok") },
        )
        val guard = ConfirmationGuard()
        assertEquals(
            ConfirmationGuard.Decision.ALLOW,
            guard.beforeExecute(callTool, """{"name_or_number":"жене"}""", "tg"),
        )
        assertNull(guard.pending)
    }

    @Test
    fun keepsWaitingOnUnrelatedUtterance() {
        val guard = ConfirmationGuard()
        guard.beforeExecute(sensitiveTool, "{}", "send")
        assertEquals(
            ConfirmationGuard.Decision.AWAIT_CONFIRMATION,
            guard.onUserUtterance("что ты сказал?"),
        )
        assertTrue(guard.pending != null)
    }

    @Test
    fun deletionPending_clearRefusalDropsPendingWithoutAllow() {
        val refusals = listOf("нет, не делай", "не подтверждаю", "do not confirm")
        for (phrase in refusals) {
            val guard = ConfirmationGuard()
            assertEquals(
                ConfirmationGuard.Decision.AWAIT_CONFIRMATION,
                guard.beforeExecute(sensitiveTool, """{"id":"1"}""", "Удалить заметку"),
            )
            assertEquals(
                "expected DENY for '$phrase'",
                ConfirmationGuard.Decision.DENY,
                guard.onUserUtterance(phrase),
            )
            assertNull(guard.pending)
            assertNull(guard.consumePending())
        }
    }

    @Test
    fun daKonechno_authorizesOnlyOnce() {
        val guard = ConfirmationGuard()
        guard.beforeExecute(sensitiveTool, """{"id":"1"}""", "Удалить задачу")
        assertEquals(
            ConfirmationGuard.Decision.ALLOW,
            guard.onUserUtterance("да, конечно"),
        )
        assertTrue(guard.consumePending() != null)
        assertNull(guard.pending)
        // Second assent with nothing pending must not resurrect the action.
        assertEquals(ConfirmationGuard.Decision.ALLOW, guard.onUserUtterance("да, конечно"))
        assertNull(guard.consumePending())
    }

    @Test
    fun ambiguousReply_keepsPending() {
        val guard = ConfirmationGuard()
        guard.beforeExecute(sensitiveTool, """{"id":"1"}""", "Удалить заметку")
        assertEquals(
            ConfirmationGuard.Decision.AWAIT_CONFIRMATION,
            guard.onUserUtterance("да нет"),
        )
        assertEquals("Удалить заметку", guard.pending?.summary)
        assertEquals(
            ConfirmationGuard.Decision.AWAIT_CONFIRMATION,
            guard.onUserUtterance("отправь сообщение маме да"),
        )
        assertTrue(guard.pending != null)
    }

    @Test
    fun matcherIsSoleAuthority_noPrefixFallbackAllow() {
        val guard = ConfirmationGuard()
        guard.beforeExecute(sensitiveTool, "{}", "Удалить")
        // Would formerly match CONFIRM via endsWith(" подтверждаю"); must deny as veto.
        assertEquals(
            ConfirmationGuard.Decision.DENY,
            guard.onUserUtterance("я не подтверждаю"),
        )
        assertNull(guard.pending)
    }
}
