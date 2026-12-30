package ru.vox.assistant.data.ondevice

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys

/** Hugging Face token storage. Implementations MUST never log token values. */
interface OnDeviceHfTokenStore {
    var token: String
}

/**
 * Stores the optional Hugging Face token in EncryptedSharedPreferences (Android Keystore).
 * Migrates a legacy plaintext value from [OnDeviceModelStore] prefs once, then clears it.
 */
class EncryptedOnDeviceHfTokenStore(
    context: Context,
    private val legacyPrefsName: String = OnDeviceModelStore.PREFS_NAME,
) : OnDeviceHfTokenStore {

    private val appContext = context.applicationContext
    private val masterKeyAlias = MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC)

    private val prefs: SharedPreferences = EncryptedSharedPreferences.create(
        PREFS_NAME,
        masterKeyAlias,
        appContext,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    init {
        migrateLegacyTokenIfNeeded()
    }

    override var token: String
        get() = prefs.getString(KEY_HF_TOKEN, "").orEmpty()
        set(value) {
            val trimmed = value.trim()
            prefs.edit().apply {
                if (trimmed.isEmpty()) remove(KEY_HF_TOKEN) else putString(KEY_HF_TOKEN, trimmed)
            }.apply()
            clearLegacyToken()
        }

    private fun migrateLegacyTokenIfNeeded() {
        if (prefs.contains(KEY_HF_TOKEN)) return
        val legacy = appContext.getSharedPreferences(legacyPrefsName, Context.MODE_PRIVATE)
        val legacyToken = legacy.getString(LEGACY_KEY_HF_TOKEN, null)?.trim().orEmpty()
        if (legacyToken.isEmpty()) return
        prefs.edit().putString(KEY_HF_TOKEN, legacyToken).apply()
        legacy.edit().remove(LEGACY_KEY_HF_TOKEN).apply()
    }

    private fun clearLegacyToken() {
        runCatching {
            appContext.getSharedPreferences(legacyPrefsName, Context.MODE_PRIVATE)
                .edit()
                .remove(LEGACY_KEY_HF_TOKEN)
                .apply()
        }
    }

    companion object {
        const val PREFS_NAME = "vox_on_device_hf_secrets"
        const val KEY_HF_TOKEN = "hf_token"
        const val LEGACY_KEY_HF_TOKEN = "hf_token"
    }
}

/** In-memory store for unit tests. */
class InMemoryOnDeviceHfTokenStore(
    initial: String = "",
) : OnDeviceHfTokenStore {
    @Volatile
    override var token: String = initial.trim()
        set(value) {
            field = value.trim()
        }
}
