package ru.vox.assistant.data.scenarios

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import ru.vox.core.data.scenarios.CustomScenarioRow
import ru.vox.core.data.scenarios.ScenarioType
import ru.vox.core.data.scenarios.ScenarioStore

/**
 * Merges versioned builtin packs with SQLite enable prefs and custom scenarios.
 */
class ScenarioRegistry(
    private val store: ScenarioStore,
    private val builtins: () -> List<ScenarioDefinition> = { BuiltinScenarioPacks.all() },
) {
    private val _scenarios = MutableStateFlow<List<Scenario>>(emptyList())
    val scenarios: StateFlow<List<Scenario>> = _scenarios.asStateFlow()

    init {
        refresh()
    }

    fun refresh(): List<Scenario> {
        val merged = merge(builtins(), store.enablePrefs(), store.listCustom())
        _scenarios.value = merged
        return merged
    }

    fun listAll(): List<Scenario> = _scenarios.value.ifEmpty { refresh() }

    fun listByCategory(categoryId: String): List<Scenario> =
        listAll().filter { it.categoryId == categoryId }

    fun listEnabled(): List<Scenario> = listAll().filter { it.enabled }

    fun get(id: String): Scenario? = listAll().firstOrNull { it.id == id }

    fun setEnabled(scenarioId: String, enabled: Boolean) {
        val custom = store.getCustom(scenarioId)
        if (custom != null) {
            store.updateCustom(scenarioId, enabled = enabled)
        } else {
            store.setEnabled(scenarioId, enabled)
        }
        refresh()
    }

    fun createCustom(
        categoryId: String,
        title: String,
        prompt: String,
        mutating: Boolean = false,
        enabled: Boolean = true,
    ): Scenario {
        val row = store.createCustom(
            categoryId = categoryId,
            title = title,
            prompt = prompt,
            mutating = mutating,
            enabled = enabled,
        )
        refresh()
        return get(row.id)!!
    }

    fun updateCustom(
        id: String,
        title: String? = null,
        prompt: String? = null,
        categoryId: String? = null,
        mutating: Boolean? = null,
        enabled: Boolean? = null,
    ): Scenario? {
        store.updateCustom(
            id = id,
            title = title,
            prompt = prompt,
            categoryId = categoryId,
            mutating = mutating,
            enabled = enabled,
        ) ?: return null
        refresh()
        return get(id)
    }

    fun deleteCustom(id: String): Boolean {
        val ok = store.deleteCustom(id)
        if (ok) refresh()
        return ok
    }

    companion object {
        fun merge(
            builtins: List<ScenarioDefinition>,
            prefs: Map<String, Boolean>,
            customs: List<CustomScenarioRow>,
        ): List<Scenario> {
            val builtinScenarios = builtins.filterNot { it.cleanupOnly }.map { def ->
                Scenario(
                    definition = def,
                    enabled = prefs[def.id] ?: def.enabledDefault,
                )
            }
            val customScenarios = customs.map { row ->
                Scenario(
                    definition = row.toDefinition(),
                    enabled = row.enabled,
                )
            }
            return builtinScenarios + customScenarios
        }

        fun CustomScenarioRow.toDefinition(): ScenarioDefinition = ScenarioDefinition(
            id = id,
            categoryId = categoryId,
            titleRu = title,
            titleEn = title,
            type = ScenarioType.CUSTOM,
            enabledDefault = enabled,
            prompt = prompt,
            promptEn = prompt,
            mutating = mutating || ScenarioDeleteSafety.looksLikeDelete(prompt),
        )
    }
}
