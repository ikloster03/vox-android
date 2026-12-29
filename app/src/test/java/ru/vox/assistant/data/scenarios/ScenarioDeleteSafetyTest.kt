package ru.vox.assistant.data.scenarios

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScenarioDeleteSafetyTest {

    @Test
    fun requiresConfirmation_whenDeleteOrCleanupPresent() {
        val create = BuiltinScenarioPacks.all().first { it.id == "clocks.alarm.create" }
        val browse = BuiltinScenarioPacks.all().first { it.id == "browser.open_and_read_title" }
        assertTrue(ScenarioDeleteSafety.requiresConfirmation(listOf(create)))
        assertFalse(ScenarioDeleteSafety.requiresConfirmation(listOf(browse)))
    }

    @Test
    fun artifactPlan_listsCreateAndDelete() {
        val create = BuiltinScenarioPacks.all().first { it.id == "clocks.alarm.create" }
        val plan = ScenarioDeleteSafety.artifactPlan(listOf(create))
        assertTrue(plan.creates.contains(BuiltinScenarioPacks.VOX_TEST_LABEL))
        assertTrue(plan.deletes.contains(BuiltinScenarioPacks.VOX_TEST_LABEL))
        assertTrue(plan.confirmationLinesRu().isNotEmpty())
    }

    @Test
    fun canDelete_onlyTrackedAndIdentified() {
        val tracked = mutableSetOf("Vox тест")
        assertEquals(
            ScenarioDeleteSafety.DeleteDecision.ALLOW,
            ScenarioDeleteSafety.canDeleteArtifact("Vox тест", tracked, positivelyIdentified = true),
        )
        assertEquals(
            ScenarioDeleteSafety.DeleteDecision.SKIP_UNIDENTIFIED,
            ScenarioDeleteSafety.canDeleteArtifact("Vox тест", tracked, positivelyIdentified = false),
        )
        assertEquals(
            ScenarioDeleteSafety.DeleteDecision.REFUSE,
            ScenarioDeleteSafety.canDeleteArtifact("other", tracked, positivelyIdentified = true),
        )
        assertEquals(
            ScenarioDeleteSafety.DeleteDecision.REFUSE,
            ScenarioDeleteSafety.canDeleteArtifact(null, tracked, positivelyIdentified = true),
        )
    }
}
