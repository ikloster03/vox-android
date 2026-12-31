package ru.vox.architecture.fitness

/**
 * Stable identity for a forbidden source→target import edge.
 * Keyed by repo-relative file path + imported FQN (never line numbers).
 */
@kotlinx.serialization.Serializable
data class ImportEdge(
    val sourceFile: String,
    val importedFqn: String,
) {
    fun key(): String = "$sourceFile::$importedFqn"

    override fun toString(): String = "$sourceFile → $importedFqn"
}

data class FitnessViolation(
    val checkId: String,
    val source: String,
    val target: String,
    val boundary: String,
    val detail: String = "",
) {
    fun format(): String = buildString {
        append(checkId)
        append(": source=")
        append(source)
        append(" target=")
        append(target)
        append(" boundary=")
        append(boundary)
        if (detail.isNotBlank()) {
            append(" detail=")
            append(detail)
        }
    }
}

enum class CheckActivation {
    Active,
    Inactive,
}

data class CheckReport(
    val checkId: String,
    val activation: CheckActivation,
    val statusDetail: String,
    val violations: List<FitnessViolation> = emptyList(),
) {
    val isFailure: Boolean
        get() = violations.isNotEmpty() ||
            (activation == CheckActivation.Inactive && statusDetail.isBlank())
}

data class ModuleEdge(
    val from: String,
    val to: String,
) {
    override fun toString(): String = "$from → $to"
}

object ArchitectureModules {
    val EXISTING_MODULE_DIRS = checkNotNull(System.getProperty("vox.modules"))
        .split(',').filter { it.isNotBlank() }
        .also { require(it.isNotEmpty()) { "No production modules configured" } }

    const val DATA_PACKAGE_PREFIX = "ru.vox.assistant.data"
    const val UI_PACKAGE_PREFIX = "ru.vox.assistant.ui"
    const val APP_PACKAGE_PREFIX = "ru.vox.assistant"
}
