package ru.vox.core.agent

import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfirmationGuardTest {

    private fun ConfirmationGuard.reply(text: String) =
        resolveAndConsume(requireNotNull(pending), text)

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
    fun projectDeletionAfterAppSelectionRequiresFreshApprovalForEachTarget() {
        val tool = safeTool.copy(name = VoxTasksTools.PROJECTS)
        val guard = ConfirmationGuard()
        assertEquals(
            ConfirmationGuard.Decision.ALLOW,
            guard.beforeExecute(safeTool.copy(name = "open_app"), "{}", "open"),
        )
        val args = """{"action":"delete","name":"A","id":"7"}"""
        assertEquals(
            ConfirmationGuard.Decision.AWAIT_CONFIRMATION,
            guard.beforeExecute(tool, args, "delete A"),
        )
        val first = requireNotNull(guard.pending)
        guard.beforeExecute(tool, args.replace("7", "8"), "delete B")
        assertEquals(ConfirmationGuard.Decision.DENY, guard.resolveAndConsume(first, "да"))
        assertEquals(ConfirmationGuard.Decision.ALLOW, guard.reply("да"))
    }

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
        assertEquals(ConfirmationGuard.Decision.ALLOW, guard.reply("да"))
        assertNull(guard.pending)
    }

    @Test
    fun confirmsWithPodtverzhdayu() {
        val guard = ConfirmationGuard()
        guard.beforeExecute(sensitiveTool, "{}", "send")
        assertEquals(ConfirmationGuard.Decision.ALLOW, guard.reply("подтверждаю"))
        assertNull(guard.pending)
    }

    @Test
    fun cancelsWithOtmena() {
        val guard = ConfirmationGuard()
        guard.beforeExecute(sensitiveTool, "{}", "send")
        assertEquals(ConfirmationGuard.Decision.DENY, guard.reply("отмена"))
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
            guard.reply("что ты сказал?"),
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
                guard.reply(phrase),
            )
            assertNull(guard.pending)
        }
    }

    @Test
    fun daKonechno_authorizesOnlyOnce() {
        val guard = ConfirmationGuard()
        guard.beforeExecute(sensitiveTool, """{"id":"1"}""", "Удалить задачу")
        val request = requireNotNull(guard.pending)
        assertEquals(
            ConfirmationGuard.Decision.ALLOW,
            guard.resolveAndConsume(request, "да, конечно"),
        )
        assertNull(guard.pending)
        assertEquals(
            ConfirmationGuard.Decision.DENY,
            guard.resolveAndConsume(request, "да, конечно"),
        )
    }

    @Test
    fun concurrentReplies_onlyOneCanClaimTheSameRequest() {
        val guard = ConfirmationGuard()
        guard.beforeExecute(sensitiveTool, "{}", "delete")
        val request = requireNotNull(guard.pending)
        val start = CyclicBarrier(2)
        val pool = Executors.newFixedThreadPool(2)
        try {
            val replies = listOf("да", "confirm").map { phrase ->
                pool.submit<ConfirmationGuard.Decision> {
                    start.await(5, TimeUnit.SECONDS)
                    guard.resolveAndConsume(request, phrase)
                }
            }
            val decisions = replies.map { it.get(10, TimeUnit.SECONDS) }
            assertEquals(1, decisions.count { it == ConfirmationGuard.Decision.ALLOW })
            assertEquals(1, decisions.count { it == ConfirmationGuard.Decision.DENY })
            assertNull(guard.pending)
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun clearedReplyCannotClaimAnIdenticalReplacement() {
        val guard = ConfirmationGuard()
        guard.beforeExecute(sensitiveTool, "{}", "delete")
        val old = requireNotNull(guard.pending)
        guard.clear()
        assertEquals(ConfirmationGuard.Decision.DENY, guard.resolveAndConsume(old, "да"))
        guard.beforeExecute(sensitiveTool, "{}", "delete")
        assertEquals(ConfirmationGuard.Decision.DENY, guard.resolveAndConsume(old, "да"))
        assertTrue(guard.pending !== old && guard.pending != null)
    }

    @Test
    fun ambiguousReply_keepsPending() {
        val guard = ConfirmationGuard()
        guard.beforeExecute(sensitiveTool, """{"id":"1"}""", "Удалить заметку")
        assertEquals(
            ConfirmationGuard.Decision.AWAIT_CONFIRMATION,
            guard.reply("да нет"),
        )
        assertEquals("Удалить заметку", guard.pending?.summary)
        assertEquals(
            ConfirmationGuard.Decision.AWAIT_CONFIRMATION,
            guard.reply("отправь сообщение маме да"),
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
            guard.reply("я не подтверждаю"),
        )
        assertNull(guard.pending)
    }
}
