package ru.vox.assistant.data.scenarios

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.core.data.scenarios.ScenarioType

class ScenarioAgentExecutorTest {

    private class FakeAgent(private val confirmFirst: Boolean) : ScenarioAgentExecutor.Agent {
        val submitted = mutableListOf<String>()
        var ended = false
        private var st = ScenarioAgentExecutor.AgentState(false, 0, false, false, null, "", false, emptyList())
        override fun state() = st
        override fun submit(text: String) {
            submitted += text
            val seq = st.completedSeq + 1
            st = if (confirmFirst && submitted.size == 1) {
                st.copy(completedSeq = seq, awaitingConfirmation = true, confirmationSummary = "Удалить заметку")
            } else {
                st.copy(
                    completedSeq = seq, awaitingConfirmation = false, responseText = "Готово",
                    tools = listOf("open_app"),
                )
            }
        }
        override fun end() {
            ended = true
        }
    }

    private val device = FakeClockDevice()

    private fun item(prompt: String) = ScenarioQueueBuilder.QueueItem(
        Scenario(ScenarioDefinition("c1", "clocks", "Свой", "Свой", ScenarioType.CUSTOM, prompt = prompt), true),
        device.pkg,
        "Часы",
        "clocks",
    )

    private fun ctx(answer: Boolean) =
        ScenarioBatchSession.RunContext(ScenarioArtifactLedger(), { false }, true, askUser = { answer })

    @Test
    fun promptIsSubmittedVerbatim() = runTest {
        val agent = FakeAgent(false)
        val r = ScenarioAgentExecutor(device, agent).execute(item("Покажи будильники"), ctx(true))
        assertEquals(listOf("Покажи будильники"), agent.submitted)
        assertEquals(ScenarioRunStatus.PASSED, r.status)
        assertTrue(agent.ended)
    }

    @Test
    fun confirmationWaitsForUser() = runTest {
        val agent = FakeAgent(true)
        val r = ScenarioAgentExecutor(device, agent).execute(item("Удали заметку"), ctx(true))
        assertEquals(listOf("Удали заметку", "подтверждаю"), agent.submitted)
        assertEquals(ScenarioRunStatus.PASSED, r.status)
    }

    @Test
    fun declinedConfirmationSkips() = runTest {
        val agent = FakeAgent(true)
        val r = ScenarioAgentExecutor(device, agent).execute(item("Удали заметку"), ctx(false))
        assertEquals(1, agent.submitted.size)
        assertEquals(ScenarioRunStatus.SKIPPED, r.status)
        assertTrue(agent.ended)
    }

    @Test
    fun channelLessSendWithoutDefaultAsks() {
        assertTrue(ScenarioAgentExecutor.needsChannelConfirmation("Отправь маме привет", false))
        assertFalse(ScenarioAgentExecutor.needsChannelConfirmation("Отправь маме привет", true))
        assertFalse(ScenarioAgentExecutor.needsChannelConfirmation("Отправь маме в Telegram привет", false))
    }
}
