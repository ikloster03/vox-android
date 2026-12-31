package ru.vox.architecture.fitness

/**
 * Stable identity for a forbidden source→target import edge.
 * Keyed by repo-relative file path + imported FQN (never line numbers).
 */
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
    /**
     * Gradle module directory names that must have production Kotlin sources.
     * Intentionally excludes `:architecture-fitness` (JVM harness / test module —
     * keep in sync with `architectureScannedModules` in its build.gradle.kts).
     */
    val EXISTING_MODULE_DIRS: List<String> = listOf(
        "app",
        "core-debug",
        "core-data",
        "core-llm",
        "core-agent",
        "core-audio-stt",
        "feature-voice-assistant",
        "feature-a11y",
    )

    const val DATA_PACKAGE_PREFIX = "ru.vox.assistant.data"
    const val UI_PACKAGE_PREFIX = "ru.vox.assistant.ui"
    const val APP_PACKAGE_PREFIX = "ru.vox.assistant"
}
