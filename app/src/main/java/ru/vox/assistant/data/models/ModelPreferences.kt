package ru.vox.assistant.data.models

import android.content.Context
import android.content.SharedPreferences

interface ModelPrefs {
    var wifiOnly: Boolean
    var activeSttModelId: String
    var activeLlmModelId: String?
    /**
     * Flattened RecognitionService component (`package/class`) or package name.
     * Empty string = automatic ranking (Google Speech Services before AiAi).
     */
    var preferredRecognitionService: String
    fun customUrl(modelId: String): String?
    fun setCustomUrl(modelId: String, url: String?)
    fun resolveUrl(model: CatalogModel): String?
}

/**
 * Persists model-download preferences (Wi-Fi guard, active selection, custom URLs).
 */
class ModelPreferences(
    context: Context,
    prefsName: String = PREFS_NAME,
) : ModelPrefs {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    override var wifiOnly: Boolean
        get() = prefs.getBoolean(KEY_WIFI_ONLY, true)
        set(value) {
            prefs.edit().putBoolean(KEY_WIFI_ONLY, value).apply()
        }

    override var activeSttModelId: String
        get() = prefs.getString(KEY_ACTIVE_STT, ModelCatalog.SYSTEM_STT_ID)
            ?: ModelCatalog.SYSTEM_STT_ID
        set(value) {
            prefs.edit().putString(KEY_ACTIVE_STT, value).apply()
        }

    override var activeLlmModelId: String?
        get() = prefs.getString(KEY_ACTIVE_LLM, null)
        set(value) {
            prefs.edit().putString(KEY_ACTIVE_LLM, value).apply()
        }

    override var preferredRecognitionService: String
        get() = prefs.getString(KEY_PREFERRED_RECOGNITION, "") ?: ""
        set(value) {
            prefs.edit().putString(KEY_PREFERRED_RECOGNITION, value.trim()).apply()
        }

    override fun customUrl(modelId: String): String? =
        prefs.getString(customUrlKey(modelId), null)

    override fun setCustomUrl(modelId: String, url: String?) {
        prefs.edit().apply {
            if (url.isNullOrBlank()) {
                remove(customUrlKey(modelId))
            } else {
                putString(customUrlKey(modelId), url.trim())
            }
        }.apply()
    }

    override fun resolveUrl(model: CatalogModel): String? {
        val source = model.source as? ModelSource.Downloadable ?: return null
        return customUrl(model.id)?.takeIf { it.isNotBlank() } ?: source.defaultUrl
    }

    companion object {
        const val PREFS_NAME = "vox_model_prefs"
        private const val KEY_WIFI_ONLY = "wifi_only"
        private const val KEY_ACTIVE_STT = "active_stt_model"
        private const val KEY_ACTIVE_LLM = "active_llm_model"
        private const val KEY_PREFERRED_RECOGNITION = "preferred_recognition_service"

        private fun customUrlKey(modelId: String) = "custom_url_$modelId"
    }
}
