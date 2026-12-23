package ru.vox.assistant.i18n

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import java.util.Locale

/**
 * Applies and resolves per-app locales without requiring [androidx.appcompat.app.AppCompatActivity].
 * Uses [AppCompatDelegate.setApplicationLocales] (persisted by AppCompat) plus
 * [Context.createConfigurationContext] wrapping for Activities on all API levels.
 */
object AppLocaleController {

    fun applyPreference(preference: AppLanguage) {
        val locales = when (preference) {
            AppLanguage.SYSTEM -> LocaleListCompat.getEmptyLocaleList()
            AppLanguage.EN -> LocaleListCompat.forLanguageTags("en")
            AppLanguage.RU -> LocaleListCompat.forLanguageTags("ru")
        }
        AppCompatDelegate.setApplicationLocales(locales)
    }

    fun wrapContext(base: Context, preference: AppLanguage): Context {
        val effective = resolveEffective(preference, deviceLocale(base))
        // Pin the effective locale on the Activity context so resources and Locale.getDefault()
        // match STT/TTS/agent even when preference is SYSTEM (non-ru → English fallback).
        return configureContext(base, effective.toLocale())
    }

    fun resolveEffective(
        preference: AppLanguage,
        systemLocale: Locale = Locale.getDefault(),
    ): EffectiveAppLanguage = AppLanguageResolver.resolveEffective(preference, systemLocale)

    /**
     * Best-effort device/system locale that ignores the current app override when possible.
     */
    fun deviceLocale(context: Context): Locale {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val lm = context.getSystemService(LocaleManager::class.java)
            val system = lm?.systemLocales
            if (system != null && !system.isEmpty) return system[0]
        }
        val systemConfig = Resources.getSystem().configuration
        val locales = systemConfig.locales
        return if (locales.size() > 0) locales[0] else Locale.getDefault()
    }

    private fun configureContext(base: Context, locale: Locale): Context {
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocales(LocaleList(locale))
        return base.createConfigurationContext(config)
    }
}