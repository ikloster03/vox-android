package ru.vox.assistant.data.scenarios

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.assistant.data.scenarios.ScenarioDeleteSafety.DeleteDecision
import ru.vox.core.data.scenarios.ScenarioType

class ScenarioDeleteSafetyTest {

    private val pkg = "com.android.deskclock"
    private val artifact = ScenarioArtifact(ScenarioArtifactKind.ALARM, pkg, "Vox тест", 1L, "10:30")

    @Test
    fun onlyRunCreatedArtifactsCanBeDeleted() {
        assertEquals(DeleteDecision.REFUSE, ScenarioDeleteSafety.canDeleteArtifact(null, pkg, 1))
        assertEquals(DeleteDecision.REFUSE, ScenarioDeleteSafety.canDeleteArtifact(artifact, "other.app", 1))
        assertEquals(DeleteDecision.ALLOW, ScenarioDeleteSafety.canDeleteArtifact(artifact, pkg, 1))
    }

    @Test
    fun unidentifiedOrAmbiguousArtifactIsSkipped() {
        assertEquals(DeleteDecision.SKIP_UNIDENTIFIED, ScenarioDeleteSafety.canDeleteArtifact(artifact, pkg, 0))
        assertEquals(DeleteDecision.SKIP_UNIDENTIFIED, ScenarioDeleteSafety.canDeleteArtifact(artifact, pkg, 2))
    }

    @Test
    fun confirmationListsExactlyWhatIsCreatedAndDeleted() {
        val defs = listOf("clocks.alarm.create", "clocks.alarm.edit", "clocks.alarm.delete")
            .map { BuiltinScenarioPacks.byId(it)!! }
        assertTrue(ScenarioDeleteSafety.requiresConfirmation(defs))
        assertEquals(
            listOf(
                "Будет создан и затем удалён будильник «Vox тест». " +
                    "Старые будильники «Vox тест» от прошлых тестов тоже будут удалены",
            ),
            ScenarioDeleteSafety.artifactPlan(defs).confirmationLines(true),
        )
    }

    @Test
    fun nonDeletingScenariosNeedNoConfirmation() {
        val defs = listOf("browser.open_and_read_title", "clocks.timer.start").map { BuiltinScenarioPacks.byId(it)!! }
        assertFalse(ScenarioDeleteSafety.requiresConfirmation(defs))
    }

    @Test
    fun customDeletePromptNeedsConfirmation() {
        val custom = ScenarioDefinition("c", "notes", "Свой", "Свой", ScenarioType.CUSTOM, prompt = "Удали заметку")
        assertTrue(ScenarioDeleteSafety.requiresConfirmation(listOf(custom)))
    }
}
