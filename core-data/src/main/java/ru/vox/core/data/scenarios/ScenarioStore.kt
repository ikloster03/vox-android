package ru.vox.core.data.scenarios

interface ScenarioStore {
    fun enablePrefs(): Map<String, Boolean>
    fun setEnabled(scenarioId: String, enabled: Boolean)
    fun listCustom(): List<CustomScenarioRow>
    fun getCustom(id: String): CustomScenarioRow?
    fun createCustom(
        categoryId: String,
        title: String,
        prompt: String,
        mutating: Boolean = false,
        enabled: Boolean = true,
        id: String? = null,
    ): CustomScenarioRow
    fun updateCustom(
        id: String,
        title: String? = null,
        prompt: String? = null,
        categoryId: String? = null,
        mutating: Boolean? = null,
        enabled: Boolean? = null,
    ): CustomScenarioRow?
    fun deleteCustom(id: String): Boolean
}
