package ru.vox.assistant.data.scenarios

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.core.data.scenarios.CustomScenarioRow
import ru.vox.core.data.scenarios.ScenarioType

class ScenarioRegistryTest {

    @Test
    fun merge_builtinsWithEnableFlagsAndCustoms() {
        val builtins = BuiltinScenarioPacks.all().take(3)
        val prefs = mapOf(builtins.first().id to false)
        val customs = listOf(
            CustomScenarioRow(
                id = "custom-1",
                categoryId = "browser",
                title = "Custom",
                prompt = "Open browser",
                mutating = false,
                enabled = true,
                createdAtMs = 1L,
                updatedAtMs = 1L,
            ),
        )
        val merged = ScenarioRegistry.merge(builtins, prefs, customs)
        assertEquals(builtins.size + 1, merged.size)
        assertFalse(merged.first { it.id == builtins.first().id }.enabled)
        assertEquals(ScenarioType.CUSTOM, merged.first { it.id == "custom-1" }.type)
        assertTrue(merged.first { it.id == "custom-1" }.enabled)
    }
}
