package ru.vox.core.agent

/**
 * Effective language for agent prompts, spoken step labels, and fallback user messages.
 * Independent of Android resource folders so `:core-agent` stays Android-free.
 */
enum class AgentLocale {
    EN,
    RU,
    ;

    companion object {
        fun fromLanguageTag(tag: String?): AgentLocale {
            val lang = tag?.substringBefore('-')?.lowercase().orEmpty()
            return if (lang == "ru") RU else EN
        }
    }
}
