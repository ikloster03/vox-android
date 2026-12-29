package ru.vox.assistant.data.scenarios

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.feature.a11y.AlarmGoalVerifier
import ru.vox.feature.a11y.ScreenDistiller

/**
 * Clock pack scenarios rely on AlarmGoalVerifier + labeled «Vox тест» artifacts.
 */
class ClockScenarioVerifierFixturesTest {

    @Test
    fun createScenario_usesVoxTestLabel_compatibleWithVerifier() {
        val create = BuiltinScenarioPacks.all().first { it.id == "clocks.alarm.create" }
        assertEquals(BuiltinScenarioPacks.VOX_TEST_LABEL, create.createsArtifactLabel)
        assertEquals("alarm_goal", create.verifierId)
        assertTrue(create.steps.any { it.id == "verify" })
    }

    @Test
    fun disableEnable_referenceSetToggle() {
        val disable = BuiltinScenarioPacks.all().first { it.id == "clocks.alarm.disable" }
        val enable = BuiltinScenarioPacks.all().first { it.id == "clocks.alarm.enable" }
        assertTrue(disable.prompt.contains("set_toggle"))
        assertTrue(enable.prompt.contains("set_toggle"))
        assertEquals("alarm_goal", disable.verifierId)
        assertEquals("alarm_goal", enable.verifierId)
    }

    @Test
    fun alarmGoalVerifier_matchesLabeledOneOffOnFixtureNodes() {
        val nodes = listOf(
            ScreenDistiller.DistilledNode(
                id = 1,
                text = "08:15",
                left = 48,
                top = 400,
                right = 280,
                bottom = 500,
                row = "08:15 Однократно | ${BuiltinScenarioPacks.VOX_TEST_LABEL}",
            ),
            ScreenDistiller.DistilledNode(
                id = 2,
                text = "Однократно | ${BuiltinScenarioPacks.VOX_TEST_LABEL}",
                left = 48,
                top = 500,
                right = 900,
                bottom = 560,
                row = "08:15 Однократно | ${BuiltinScenarioPacks.VOX_TEST_LABEL}",
            ),
            ScreenDistiller.DistilledNode(
                id = 3,
                text = "Включено",
                desc = "Будильник",
                cls = "SlidingButton",
                clickable = true,
                checked = true,
                left = 981,
                top = 440,
                right = 1100,
                bottom = 540,
                row = "08:15 Однократно | ${BuiltinScenarioPacks.VOX_TEST_LABEL}",
            ),
        )
        val verification = AlarmGoalVerifier.verify(
            nodes = nodes,
            goal = AlarmGoalVerifier.Goal(
                timeHhMm = "08:15",
                desiredChecked = true,
                subtitle = BuiltinScenarioPacks.VOX_TEST_LABEL,
            ),
        )
        assertTrue(verification.found)
        assertTrue(verification.passed)
        assertFalse(verification.ambiguous)
    }
}
