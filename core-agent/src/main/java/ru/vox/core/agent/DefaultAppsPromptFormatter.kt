package ru.vox.core.agent

/**
 * Pure helpers for injecting Vox default-app selections into the agent system prompt
 * and for testing clarify-vs-default policy.
 */
data class DefaultAppPromptEntry(
    val categoryId: String,
    val categoryLabelRu: String,
    val packageName: String,
    val appLabel: String,
)

object DefaultAppsPromptFormatter {

    const val BLOCK_HEADER = "Приложения по умолчанию в Vox:"

    fun formatBlock(entries: List<DefaultAppPromptEntry>): String? {
        if (entries.isEmpty()) return null
        val body = entries.joinToString(", ") { entry ->
            val label = entry.categoryLabelRu.replaceFirstChar { ch ->
                ch.lowercaseChar()
            }
            "$label = ${entry.appLabel} (${entry.packageName})"
        }
        return "$BLOCK_HEADER $body."
    }

    /**
     * Whether the agent should ask which channel/app to use for an ambiguous send.
     * Explicit user naming always wins; a configured messenger/SMS/mail default suppresses asking.
     */
    fun shouldAskChannelOrApp(
        userExplicitlyNamedAppOrChannel: Boolean,
        hasRelevantDefault: Boolean,
    ): Boolean {
        if (userExplicitlyNamedAppOrChannel) return false
        if (hasRelevantDefault) return false
        return true
    }

    fun hasCategory(entries: List<DefaultAppPromptEntry>, categoryId: String): Boolean =
        entries.any { it.categoryId.equals(categoryId, ignoreCase = true) }
}
