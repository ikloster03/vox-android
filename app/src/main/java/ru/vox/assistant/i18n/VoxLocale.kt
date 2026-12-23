package ru.vox.assistant.i18n

import android.content.Context
import ru.vox.assistant.VoxApp
import ru.vox.core.agent.AgentLocale

/** Helpers to read the effective app language from a [Context]. */
object VoxLocale {

    fun preference(context: Context): AppLanguage {
        val app = context.applicationContext
        return if (app is VoxApp && app.hasLanguagePreferences()) {
            app.languagePreferences.load()
        } else {
            LanguagePreferences(context).load()
        }
    }

    fun effective(context: Context): EffectiveAppLanguage {
        val pref = preference(context)
        return AppLocaleController.resolveEffective(pref, AppLocaleController.deviceLocale(context))
    }

    fun agentLocale(context: Context): AgentLocale = when (effective(context)) {
        EffectiveAppLanguage.EN -> AgentLocale.EN
        EffectiveAppLanguage.RU -> AgentLocale.RU
    }

    fun sttLanguageTag(context: Context): String = effective(context).toBcp47()

    fun ttsLocale(context: Context): java.util.Locale = effective(context).toLocale()
}
