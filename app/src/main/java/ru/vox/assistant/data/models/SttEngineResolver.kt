package ru.vox.assistant.data.models

import ru.vox.core.audio.tinyasr.TinyAsrNative
import ru.vox.core.debug.VoxDebugLog

/**
 * Resolves which STT backend is actually runnable.
 *
 * TinyASR is selectable when [libvox_tinyasr] loads and the `en-ru-uk` pack is on disk.
 * Whisper / GigaAM weights may still be downloaded, but have no runtime — fall back to
 * Android SpeechRecognizer.
 */
object SttEngineResolver {

    const val TAG = "SttResolver"

    /** True when the TinyASR native library can be loaded on this ABI. */
    fun isOnDeviceSttRuntimeReady(): Boolean = TinyAsrNative.isAvailable()

    fun isSelectableAsActiveStt(
        modelId: String,
        storage: ModelStorage? = null,
    ): Boolean {
        if (modelId == ModelCatalog.SYSTEM_STT_ID) return true
        if (modelId == ModelCatalog.TINYASR_EN_RU_UK_ID) {
            if (!TinyAsrNative.isAvailable()) return false
            return storage?.let { TinyAsrModelPack.isDownloaded(it) } ?: true
        }
        return false
    }

    /**
     * Ensures preferences point at a working STT engine.
     * Returns the effective engine model id.
     */
    fun resolveActiveSttModelId(
        preferences: ModelPrefs,
        storage: ModelStorage? = null,
    ): String {
        val requested = preferences.activeSttModelId
        if (requested == ModelCatalog.SYSTEM_STT_ID) {
            return ModelCatalog.SYSTEM_STT_ID
        }
        if (requested == ModelCatalog.TINYASR_EN_RU_UK_ID) {
            if (!TinyAsrNative.isAvailable()) {
                val reason = TinyAsrNative.loadErrorOrNull() ?: "native_unavailable"
                VoxDebugLog.w(
                    TAG,
                    "active STT tinyasr unavailable ($reason) — falling back to ${ModelCatalog.SYSTEM_STT_ID}",
                )
                preferences.activeSttModelId = ModelCatalog.SYSTEM_STT_ID
                return ModelCatalog.SYSTEM_STT_ID
            }
            if (storage != null && !TinyAsrModelPack.isDownloaded(storage)) {
                VoxDebugLog.w(
                    TAG,
                    "active STT tinyasr model pack missing — falling back to ${ModelCatalog.SYSTEM_STT_ID}",
                )
                preferences.activeSttModelId = ModelCatalog.SYSTEM_STT_ID
                return ModelCatalog.SYSTEM_STT_ID
            }
            return ModelCatalog.TINYASR_EN_RU_UK_ID
        }
        VoxDebugLog.w(
            TAG,
            "active STT '$requested' has no native runtime — " +
                "falling back to ${ModelCatalog.SYSTEM_STT_ID}",
        )
        preferences.activeSttModelId = ModelCatalog.SYSTEM_STT_ID
        return ModelCatalog.SYSTEM_STT_ID
    }

    fun diagnosticsSttLine(
        preferences: ModelPrefs,
        storage: ModelStorage,
    ): String {
        val effective = resolveActiveSttModelId(preferences, storage)
        return when (effective) {
            ModelCatalog.TINYASR_EN_RU_UK_ID -> {
                val loaded = if (TinyAsrModelPack.isDownloaded(storage)) "yes" else "no"
                "tinyasr (model=en-ru-uk, loaded=$loaded)"
            }
            else -> ModelCatalog.SYSTEM_STT_ID
        }
    }
}
