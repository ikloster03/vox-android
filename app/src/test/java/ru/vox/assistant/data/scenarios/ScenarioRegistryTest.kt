package ru.vox.assistant.data.scenarios

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.assistant.data.defaultapps.DefaultAppCategory
import ru.vox.assistant.data.defaultapps.DefaultAppSelection
import ru.vox.core.data.scenarios.CustomScenarioRow
import ru.vox.core.data.scenarios.ScenarioStore
import ru.vox.core.data.scenarios.ScenarioType

class ScenarioRegistryTest {

    private class MemoryStore : ScenarioStore {
        val prefs = mutableMapOf<String, Boolean>()
        val rows = linkedMapOf<String, CustomScenarioRow>()
        private var next = 0
        override fun enablePrefs() = prefs.toMap()
        override suspend fun setEnabled(scenarioId: String, enabled: Boolean) {
            prefs[scenarioId] = enabled
        }
        override fun listCustom() = rows.values.toList()
        override fun getCustom(id: String) = rows[id]
        override suspend fun createCustom(
            categoryId: String,
            title: String,
            prompt: String,
            mutating: Boolean,
            enabled: Boolean,
            id: String?,
        ): CustomScenarioRow {
            val row =
                CustomScenarioRow(
                    id ?: "c${next++}",
                    categoryId,
                    title,
                    prompt,
                    mutating,
                    enabled,
                    1L,
                    1L,
                )
            rows[row.id] = row
            return row
        }
        override suspend fun updateCustom(
            id: String,
            title: String?,
            prompt: String?,
            categoryId: String?,
            mutating: Boolean?,
            enabled: Boolean?,
        ): CustomScenarioRow? {
            val old = rows[id] ?: return null
            val row = old.copy(
                title = title ?: old.title,
                prompt = prompt ?: old.prompt,
                categoryId = categoryId ?: old.categoryId,
                mutating = mutating ?: old.mutating,
                enabled = enabled ?: old.enabled,
            )
            rows[id] = row
            return row
        }
        override suspend fun deleteCustom(id: String) = rows.remove(id) != null
    }

    @Test
    fun enableFlags_persistAcrossRegistries() = runBlocking {
        val store = MemoryStore()
        ScenarioRegistry(store).setEnabled("clocks.alarm.edit", false)
        val reloaded = ScenarioRegistry(store)
        assertFalse(reloaded.get("clocks.alarm.edit")!!.enabled)
        assertTrue(reloaded.get("clocks.alarm.create")!!.enabled)
        assertTrue(reloaded.listEnabled().none { it.id == "clocks.alarm.edit" })
    }

    @Test
    fun cleanupOnlyHelpers_areHidden() {
        assertNull(ScenarioRegistry(MemoryStore()).get("clocks.worldclock.remove_city"))
    }

    @Test
    fun customCrud() = runBlocking {
        val registry = ScenarioRegistry(MemoryStore())
        val created = registry.createCustom("browser", "Мой", "Открой сайт")
        assertEquals(ScenarioType.CUSTOM, created.type)
        registry.updateCustom(
            created.id,
            title = "Новый",
            prompt = "Открой карты",
            categoryId = "maps",
        )
        val updated = registry.get(created.id)!!
        assertEquals("Новый", updated.definition.titleRu)
        assertEquals("Открой карты", updated.definition.prompt)
        assertEquals("maps", updated.categoryId)
        registry.setEnabled(created.id, false)
        assertFalse(registry.get(created.id)!!.enabled)
        assertTrue(registry.deleteCustom(created.id))
        assertNull(registry.get(created.id))
    }

    @Test
    fun queue_keepsPackOrderAndAddsCreator() {
        val registry = ScenarioRegistry(MemoryStore())
        val selections = mapOf(
            DefaultAppCategory.CLOCKS to DefaultAppSelection("com.android.deskclock", "Часы"),
        )
        fun queue(id: String? = null) = ScenarioQueueBuilder.build(
            scenarios = registry.listAll(),
            selections = selections,
            isInstalled = { true },
            isLaunchable = { true },
            categoryFilter = "clocks",
            scenarioIdFilter = id,
        ).items.map { it.scenario.id }

        assertEquals(
            listOf(
                "clocks.alarm.create",
                "clocks.alarm.edit",
                "clocks.alarm.disable",
                "clocks.alarm.enable",
                "clocks.alarm.delete",
            ),
            queue().take(5),
        )
        assertEquals(
            listOf("clocks.alarm.create", "clocks.alarm.delete"),
            queue("clocks.alarm.delete"),
        )
    }
}
