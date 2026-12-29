package ru.vox.assistant.data.scenarios

import org.junit.Assert.assertEquals
import org.junit.Test
import ru.vox.assistant.data.scenarios.ScenarioResultClassifier.TurnOutcome

class ScenarioResultClassifierTest {

    private fun status(o: TurnOutcome) = ScenarioResultClassifier.classify(o).first

    @Test
    fun classifiesAgentOutcomes() {
        val tools = listOf("open_app")
        assertEquals(ScenarioRunStatus.PASSED, status(TurnOutcome(assistantText = "Готово", toolsUsed = tools)))
        assertEquals(ScenarioRunStatus.FAILED, status(TurnOutcome(error = "agent_failed", toolsUsed = tools)))
        assertEquals(ScenarioRunStatus.FAILED, status(TurnOutcome(assistantText = "Готово")))
        assertEquals(ScenarioRunStatus.SKIPPED, status(TurnOutcome(cancelled = true)))
        assertEquals(ScenarioRunStatus.SKIPPED, status(TurnOutcome(awaitingConfirmationAbandoned = true)))
        assertEquals(ScenarioRunStatus.SKIPPED, status(TurnOutcome(assistantText = "Через что отправить?")))
        assertEquals(ScenarioRunStatus.UNSUPPORTED, status(TurnOutcome(assistantText = "Не поддерживается")))
    }
}
