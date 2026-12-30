package ru.vox.assistant.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys
import ru.vox.core.llm.LlmConfig
import ru.vox.core.llm.LlmExecutionMode
import ru.vox.core.llm.LlmProviderKind
import ru.vox.core.llm.OnDeviceGenerateOptions
import ru.vox.core.llm.VisionLlmConfigResolver

/**
 * Persists LLM settings; API key is stored via EncryptedSharedPreferences (Android Keystore).
 */
class SecureSettingsStore(context: Context) {

    private val masterKeyAlias = MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC)

    private val prefs: SharedPreferences = EncryptedSharedPreferences.create(
        PREFS_NAME,
        masterKeyAlias,
        context,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    fun loadConfig(): LlmConfig {
        val kind = runCatching {
            LlmProviderKind.valueOf(prefs.getString(KEY_KIND, LlmProviderKind.DEEPSEEK.name)!!)
        }.getOrDefault(LlmProviderKind.DEEPSEEK)

        val headersRaw = prefs.getString(KEY_HEADERS, "").orEmpty()
        val headers = parseHeaders(headersRaw)
        val offlineFallback = prefs.getBoolean(KEY_OFFLINE_FALLBACK, true)
        val storedMode = prefs.getString(KEY_EXECUTION_MODE, null)
        val executionMode = when {
            storedMode != null -> runCatching {
                LlmExecutionMode.valueOf(storedMode)
            }.getOrElse {
                migrateExecutionMode(kind, offlineFallback)
            }
            else -> migrateExecutionMode(kind, offlineFallback)
        }

        return LlmConfig.normalize(
            LlmConfig(
                kind = kind,
                baseUrl = prefs.getString(KEY_BASE_URL, LlmConfig.DEFAULT_DEEPSEEK_BASE_URL)
                    ?: LlmConfig.DEFAULT_DEEPSEEK_BASE_URL,
                model = prefs.getString(KEY_MODEL, LlmConfig.DEFAULT_DEEPSEEK_MODEL)
                    ?: LlmConfig.DEFAULT_DEEPSEEK_MODEL,
                apiKey = prefs.getString(KEY_API_KEY, "").orEmpty(),
                extraHeaders = headers,
                offlineFallbackEnabled = offlineFallback,
                executionMode = executionMode,
                localMaxTokens = prefs.getInt(
                    KEY_LOCAL_MAX_TOKENS,
                    OnDeviceGenerateOptions.DEFAULT_MAX_TOKENS,
                ),
                localTemperature = prefs.getFloat(
                    KEY_LOCAL_TEMPERATURE,
                    OnDeviceGenerateOptions.DEFAULT_TEMPERATURE,
                ).toDouble(),
            ),
        )
    }

    fun saveConfig(config: LlmConfig) {
        val normalized = LlmConfig.normalize(config)
        prefs.edit()
            .putString(KEY_KIND, normalized.kind.name)
            .putString(KEY_BASE_URL, normalized.baseUrl)
            .putString(KEY_MODEL, normalized.model)
            .putString(KEY_API_KEY, normalized.apiKey)
            .putString(KEY_HEADERS, serializeHeaders(normalized.extraHeaders))
            .putBoolean(KEY_OFFLINE_FALLBACK, normalized.offlineFallbackEnabled)
            .putString(KEY_EXECUTION_MODE, normalized.executionMode.name)
            .putInt(KEY_LOCAL_MAX_TOKENS, normalized.localMaxTokens)
            .putFloat(KEY_LOCAL_TEMPERATURE, normalized.localTemperature.toFloat())
            .apply()
    }

    fun headersAsText(config: LlmConfig = loadConfig()): String =
        serializeHeaders(config.extraHeaders)

    data class VisionSettings(
        val enabled: Boolean = false,
        val baseUrl: String = "",
        val model: String = "",
        val apiKey: String = "",
    )

    fun loadVisionSettings(): VisionSettings = VisionSettings(
        enabled = prefs.getBoolean(KEY_VISION_FALLBACK_ENABLED, false),
        baseUrl = prefs.getString(KEY_VISION_BASE_URL, "").orEmpty(),
        model = prefs.getString(KEY_VISION_MODEL, "").orEmpty(),
        apiKey = prefs.getString(KEY_VISION_API_KEY, "").orEmpty(),
    )

    fun saveVisionSettings(settings: VisionSettings) {
        prefs.edit()
            .putBoolean(KEY_VISION_FALLBACK_ENABLED, settings.enabled)
            .putString(KEY_VISION_BASE_URL, settings.baseUrl.trim())
            .putString(KEY_VISION_MODEL, settings.model.trim())
            .putString(KEY_VISION_API_KEY, settings.apiKey.trim())
            .apply()
    }

    fun resolveVisionLlmConfig(main: LlmConfig = loadConfig()): LlmConfig {
        val vision = loadVisionSettings()
        return VisionLlmConfigResolver.resolve(
            main = main,
            visionBaseUrl = vision.baseUrl,
            visionModel = vision.model,
            visionApiKey = vision.apiKey,
        )
    }

    companion object {
        private const val PREFS_NAME = "vox_secure_settings"
        private const val KEY_KIND = "llm_kind"
        private const val KEY_BASE_URL = "llm_base_url"
        private const val KEY_MODEL = "llm_model"
        private const val KEY_API_KEY = "llm_api_key"
        private const val KEY_HEADERS = "llm_headers"
        private const val KEY_OFFLINE_FALLBACK = "llm_offline_fallback"
        private const val KEY_EXECUTION_MODE = "llm_execution_mode"
        private const val KEY_LOCAL_MAX_TOKENS = "llm_local_max_tokens"
        private const val KEY_LOCAL_TEMPERATURE = "llm_local_temperature"
        private const val KEY_VISION_FALLBACK_ENABLED = "vision_fallback_enabled"
        private const val KEY_VISION_BASE_URL = "vision_base_url"
        private const val KEY_VISION_MODEL = "vision_model"
        private const val KEY_VISION_API_KEY = "vision_api_key"

        fun migrateExecutionMode(
            kind: LlmProviderKind,
            offlineFallbackEnabled: Boolean,
        ): LlmExecutionMode = when {
            kind == LlmProviderKind.LOCAL -> LlmExecutionMode.LOCAL_ONLY
            offlineFallbackEnabled -> LlmExecutionMode.HYBRID_FALLBACK
            else -> LlmExecutionMode.CLOUD_ONLY
        }

        fun parseHeaders(raw: String): Map<String, String> {
            if (raw.isBlank()) return emptyMap()
            return raw.lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("#") }
                .mapNotNull { line ->
                    val idx = line.indexOf(':')
                    if (idx <= 0) return@mapNotNull null
                    val key = line.substring(0, idx).trim()
                    val value = line.substring(idx + 1).trim()
                    if (key.isEmpty()) null else key to value
                }
                .toMap()
        }

        fun serializeHeaders(headers: Map<String, String>): String =
            headers.entries.joinToString("\n") { "${it.key}: ${it.value}" }
    }
}
