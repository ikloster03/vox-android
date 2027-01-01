package ru.vox.assistant.ui.assistant

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.core.agent.AgentOrchestrator
import ru.vox.core.agent.BuiltinTools
import ru.vox.core.agent.ConfirmationGuard
import ru.vox.core.agent.ToolResult
import ru.vox.core.llm.ChatMessage
import ru.vox.core.llm.LlmProvider
import ru.vox.core.llm.LlmRequest
import ru.vox.core.llm.LlmResponse
import ru.vox.core.llm.LlmResult

class ConfirmationInputTest {
    private class Fixture {
        val gate = SttListenGate()
        val token = gate.begin("confirmation")
        var executions = 0
        private val registry = BuiltinTools.defaultRegistry(
            forgetFact = {
                executions++
                ToolResult.Ok("forgotten")
            },
        )
        private val guard = ConfirmationGuard()
        val agent = AgentOrchestrator(
            llm = object : LlmProvider {
                override val id = "unexpected"
                override suspend fun complete(request: LlmRequest): LlmResult =
                    error("A confirmation reply must not reach the model")
            },
            registry = registry,
            confirmationGuard = guard,
        )

        init {
            guard.beforeExecute(
                requireNotNull(registry.get(BuiltinTools.FORGET_FACT)),
                """{"query":"test"}""",
                "Удалить факт",
            )
        }

        suspend fun submit(text: String, voiceToken: Int? = null) =
            gate.acceptInput(text, voiceToken)?.let { agent.handleUserText(it) }
    }

    @Test
    fun voiceAndTypedRepliesKeepTheFullPhraseUntilResolution() = runBlocking {
        for (voice in listOf(true, false)) {
            for (phrase in listOf("нет, не делай", "no", "пожалуйста, отмена", "да, не надо", "yes, do not confirm")) {
                val fixture = Fixture()
                val result = requireNotNull(fixture.submit(phrase, if (voice) fixture.token else null))
                assertEquals(0, fixture.executions)
                assertTrue(result.toolsUsed.isEmpty())
                val mixed = phrase.startsWith("да") || phrase.startsWith("yes")
                assertEquals(mixed, fixture.agent.hasPendingConfirmation())
                assertEquals(mixed, result.awaitingConfirmation)
                if (mixed) assertTrue(result.assistantText.orEmpty().contains("Удалить факт"))
            }
        }
    }

    @Test
    fun eitherInputRetiresTheListenerBeforeALateFinal() = runBlocking {
        for (voice in listOf(true, false)) {
            val fixture = Fixture()
            fixture.submit("Да, конечно!", if (voice) fixture.token else null)
            assertFalse(fixture.agent.hasPendingConfirmation())
            assertNull(fixture.submit("да", fixture.token))
            assertEquals(1, fixture.executions)
        }
    }

    @Test
    fun ordinaryCommandsWithoutAPromptReachTheModelIntact() = runBlocking {
        for (voice in listOf(true, false)) {
            val command = "Выполни поиск слова да"
            val gate = SttListenGate()
            val input = requireNotNull(gate.acceptInput(command, if (voice) gate.begin() else null))
            var received: String? = null
            val agent = AgentOrchestrator(object : LlmProvider {
                override val id = "recording"
                override suspend fun complete(request: LlmRequest): LlmResult {
                    received = request.messages.last { it.role == "user" }.content
                    return LlmResult.Success(LlmResponse(message = ChatMessage(role = "assistant", content = "Уточните запрос")))
                }
            })
            assertFalse(agent.hasPendingConfirmation())
            agent.handleUserText(input)
            assertEquals(command, received)
        }
    }

    @Test
    fun closingTheSessionDropsPendingConsentAndLateSpeech() = runBlocking {
        val fixture = Fixture()
        fixture.gate.invalidate("dismiss")
        fixture.agent.clearPending()
        assertFalse(fixture.agent.hasPendingConfirmation())
        assertNull(fixture.submit("да", fixture.token))
        assertEquals(0, fixture.executions)
    }
}
