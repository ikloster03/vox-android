package ru.vox.assistant.data.scenarios

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScenarioBatchSummaryFormatterTest {

    @Test
    fun formatRedacted_scrubsSecrets() {
        val summary = ScenarioBatchSummary(
            batchStatus = ScenarioBatchStatus.COMPLETED,
            results = listOf(
                ScenarioResult(
                    scenarioId = "clocks.alarm.create",
                    categoryId = "clocks",
                    packageName = "com.android.deskclock",
                    appLabel = "Clock",
                    status = ScenarioRunStatus.PASSED,
                    error = "token=sk-secret-12345 bearer=abc",
                    verifierDetail = "Сообщение от Мамы",
                    steps = listOf(ScenarioStepResult("open", ScenarioRunStatus.PASSED)),
                ),
            ),
            startedAtMs = 1L,
            finishedAtMs = 2L,
        )
        val text = ScenarioBatchSummaryFormatter.formatRedacted(summary, localeIsRu = true)
        assertTrue(text.contains("clocks.alarm.create"))
        assertFalse(text.contains("sk-secret-12345"))
        assertFalse(text.contains("Мамы"))
        assertFalse(text.contains("Clock"))
        assertTrue(text.contains("steps=open:PASSED"))
    }
}
