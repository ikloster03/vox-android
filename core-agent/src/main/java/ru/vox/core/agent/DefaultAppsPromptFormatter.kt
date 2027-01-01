package ru.vox.core.agent

import vox.domain.ActionSafety
import vox.domain.Authorization

/**
 * Pure helpers for injecting Vox default-app selections into the agent system prompt
 * and for testing clarify-vs-default policy.
 */
data class DefaultAppPromptEntry(
    val categoryId: String,
    /** Localized category label for the prompt (not a storage key). */
    val categoryLabel: String,
    val packageName: String,
    val appLabel: String,
) {
    @Deprecated("Use categoryLabel", ReplaceWith("categoryLabel"))
    val categoryLabelRu: String get() = categoryLabel
}

object DefaultAppsPromptFormatter {

    const val BLOCK_HEADER_RU = "Приложения по умолчанию в Vox:"
    const val BLOCK_HEADER_EN = "Default apps in Vox:"

    /** @deprecated Use [blockHeader] with [AgentLocale]. */
    const val BLOCK_HEADER = BLOCK_HEADER_RU

    fun blockHeader(locale: AgentLocale): String = when (locale) {
        AgentLocale.RU -> BLOCK_HEADER_RU
        AgentLocale.EN -> BLOCK_HEADER_EN
    }

    fun formatBlock(
        entries: List<DefaultAppPromptEntry>,
        locale: AgentLocale = AgentLocale.RU,
    ): String? {
        if (entries.isEmpty()) return null
        val body = entries.joinToString(", ") { entry ->
            val label = entry.categoryLabel.replaceFirstChar { ch ->
                ch.lowercaseChar()
            }
            "$label = ${entry.appLabel} (${entry.packageName})"
        }
        return "${blockHeader(locale)} $body."
    }

    /**
     * Whether the agent should ask which channel/app to use for an ambiguous send.
     * Explicit user naming always wins; a configured messenger/SMS/mail default suppresses asking.
     */
    fun shouldAskChannelOrApp(
        userExplicitlyNamedAppOrChannel: Boolean,
        hasRelevantDefault: Boolean,
    ): Boolean {
        return ActionSafety.decide(
            sensitive = false,
            destructive = false,
            needsChannel = true,
            explicitChannel = userExplicitlyNamedAppOrChannel,
            defaultChannel = hasRelevantDefault,
        ) == Authorization.CLARIFY
    }

    fun hasCategory(entries: List<DefaultAppPromptEntry>, categoryId: String): Boolean =
        entries.any { it.categoryId.equals(categoryId, ignoreCase = true) }
}
