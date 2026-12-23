package ru.vox.assistant.i18n

import java.util.Locale

/**
 * User preference for application language.
 * [SYSTEM] follows the device locale with English fallback for non-Russian languages.
 */
enum class AppLanguage(val storageValue: String) {
    SYSTEM("system"),
    EN("en"),
    RU("ru"),
    ;

    companion object {
        fun fromStorage(value: String?): AppLanguage =
            entries.firstOrNull { it.storageValue.equals(value, ignoreCase = true) } ?: SYSTEM
    }
}

/** Resolved language used for UI resources, STT, TTS, and the agent. */
enum class EffectiveAppLanguage {
    EN,
    RU,
    ;

    /** BCP-47 tag for STT / TTS (`en-US` / `ru-RU`). */
    fun toBcp47(): String = when (this) {
        EN -> "en-US"
        RU -> "ru-RU"
    }

    fun toLocale(): Locale = Locale.forLanguageTag(toBcp47())

    fun toLanguageTag(): String = when (this) {
        EN -> "en"
        RU -> "ru"
    }
}

object AppLanguageResolver {
    /**
     * Resolves the effective app language from preference and the current system locale.
     *
     * - SYSTEM + system `ru*` → RU
     * - SYSTEM + any other → EN (default fallback)
     * - EN → EN
     * - RU → RU
     */
    fun resolveEffective(
        preference: AppLanguage,
        systemLocale: Locale,
    ): EffectiveAppLanguage = when (preference) {
        AppLanguage.EN -> EffectiveAppLanguage.EN
        AppLanguage.RU -> EffectiveAppLanguage.RU
        AppLanguage.SYSTEM -> {
            if (systemLocale.language.equals("ru", ignoreCase = true)) {
                EffectiveAppLanguage.RU
            } else {
                EffectiveAppLanguage.EN
            }
        }
    }
}
