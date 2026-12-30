package ru.vox.core.data.scenarios

/**
 * Persistable scenario types. Builtin definitions live in app code; only enable
 * overrides and custom rows are stored in SQLite.
 */
enum class ScenarioType {
    BUILTIN,
    CUSTOM,
}

data class CustomScenarioRow(
    val id: String,
    val categoryId: String,
    val title: String,
    val prompt: String,
    val mutating: Boolean = false,
    val enabled: Boolean = true,
    val createdAtMs: Long,
    val updatedAtMs: Long,
)

data class ScenarioEnablePref(
    val scenarioId: String,
    val enabled: Boolean,
)
