package ru.vox.core.data.scenarios

interface ScenarioStore {
    fun enablePrefs(): Map<String, Boolean>
    suspend fun setEnabled(scenarioId: String, enabled: Boolean)
    fun listCustom(): List<CustomScenarioRow>
    fun getCustom(id: String): CustomScenarioRow?
    suspend fun createCustom(
        categoryId: String,
        title: String,
        prompt: String,
        mutating: Boolean = false,
        enabled: Boolean = true,
        id: String? = null,
    ): CustomScenarioRow
    suspend fun updateCustom(
        id: String,
        title: String? = null,
        prompt: String? = null,
        categoryId: String? = null,
        mutating: Boolean? = null,
        enabled: Boolean? = null,
    ): CustomScenarioRow?
    suspend fun deleteCustom(id: String): Boolean
}
