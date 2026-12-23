package ru.vox.assistant.i18n

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Persists [AppLanguage] preference and exposes it as a [StateFlow].
 */
class LanguagePreferences(
    private val prefs: SharedPreferences,
) {
    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
    )

    private val _preference = MutableStateFlow(load())
    val preference: StateFlow<AppLanguage> = _preference.asStateFlow()

    fun load(): AppLanguage =
        AppLanguage.fromStorage(prefs.getString(KEY_LANGUAGE, AppLanguage.SYSTEM.storageValue))

    fun setPreference(language: AppLanguage) {
        prefs.edit().putString(KEY_LANGUAGE, language.storageValue).apply()
        _preference.value = language
    }

    companion object {
        const val PREFS_NAME = "vox_language_prefs"
        const val KEY_LANGUAGE = "app_language"
    }
}
