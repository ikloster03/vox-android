package ru.vox.assistant.data.scenarios

import org.junit.Assert.assertEquals
import org.junit.Test

class ScenarioResultClassifierTest {

    private val world = BuiltinScenarioPacks.all().first { it.id == "clocks.worldclock.add_city" }
    private val alarm = BuiltinScenarioPacks.all().first { it.id == "clocks.alarm.create" }

    @Test
    fun unsupported_whenAssistantSaysSo() {
        val status = ScenarioResultClassifier.classify(
            world,
            ScenarioResultClassifier.TurnOutcome(assistantText = "UNSUPPORTED: нет мирового времени"),
        )
        assertEquals(ScenarioRunStatus.UNSUPPORTED, status)
    }

    @Test
    fun failed_onError() {
        val status = ScenarioResultClassifier.classify(
            alarm,
            ScenarioResultClassifier.TurnOutcome(error = "boom"),
        )
        assertEquals(ScenarioRunStatus.FAILED, status)
    }

    @Test
    fun skipped_onCancel() {
        val status = ScenarioResultClassifier.classify(
            alarm,
            ScenarioResultClassifier.TurnOutcome(cancelled = true),
        )
        assertEquals(ScenarioRunStatus.SKIPPED, status)
    }

    @Test
    fun passed_onCleanTurn() {
        val status = ScenarioResultClassifier.classify(
            alarm,
            ScenarioResultClassifier.TurnOutcome(
                assistantText = "Будильник создан",
                toolsUsed = listOf("ui_action"),
            ),
        )
        assertEquals(ScenarioRunStatus.PASSED, status)
    }
}
