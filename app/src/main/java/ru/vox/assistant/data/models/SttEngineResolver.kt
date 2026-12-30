package ru.vox.assistant.data.models

import ru.vox.core.audio.tinyasr.TinyAsrBackend
import ru.vox.core.audio.tinyasr.TinyAsrModelHolder
import ru.vox.core.audio.tinyasr.TinyAsrNative
import ru.vox.core.audio.tinyasr.TinyAsrSttEngine
import ru.vox.core.debug.VoxDebugLog

/**
 * Resolves which STT backend is actually runnable.
 *
 * TinyASR runs when its native library loads and the model pack is on disk. Local Whisper /
 * GigaAM weights may be downloaded, but have no runtime. Anything unusable falls back to
 * Android SpeechRecognizer.
 */
object SttEngineResolver {

    const val TAG = "SttResolver"

    fun isSelectableAsActiveStt(
        modelId: String,
        storage: ModelStorage? = null,
        backend: TinyAsrBackend = TinyAsrNative,
    ): Boolean = unavailableReason(modelId, storage, backend) == null

    /**
     * Ensures preferences point at a working STT engine.
     * Returns the effective engine model id.
     */
    fun resolveActiveSttModelId(
        preferences: ModelPrefs,
        storage: ModelStorage? = null,
        backend: TinyAsrBackend = TinyAsrNative,
    ): String {
        val requested = preferences.activeSttModelId
        val reason = unavailableReason(requested, storage, backend) ?: return requested
        VoxDebugLog.w(
            TAG,
            "active STT '$requested' unavailable: $reason — " +
                "falling back to ${ModelCatalog.SYSTEM_STT_ID}",
        )
        preferences.activeSttModelId = ModelCatalog.SYSTEM_STT_ID
        return ModelCatalog.SYSTEM_STT_ID
    }

    /** Value of the `STT:` diagnostics line; `loaded` tells whether the model is in memory. */
    fun diagnosticsStt(
        preferences: ModelPrefs,
        storage: ModelStorage,
        holder: TinyAsrModelHolder = TinyAsrModelHolder.shared,
    ): String =
        when (val id = resolveActiveSttModelId(preferences, storage, holder.backend)) {
            TinyAsrModelPack.MODEL_ID ->
                "${TinyAsrSttEngine.ENGINE_ID} (model=${TinyAsrModelPack.MODEL_NAME}, " +
                    "loaded=${if (holder.isLoaded) "yes" else "no"})"
            else -> id
        }

    /** Null when usable. Without [storage] only the runtime is checked. */
    private fun unavailableReason(
        modelId: String,
        storage: ModelStorage?,
        backend: TinyAsrBackend,
    ): String? = when (modelId) {
        ModelCatalog.SYSTEM_STT_ID -> null
        TinyAsrModelPack.MODEL_ID -> when {
            !backend.isAvailable() ->
                "native library not loaded (${backend.unavailableReason ?: "unknown"})"
            storage != null && !TinyAsrModelPack.isDownloaded(storage) ->
                "model ${TinyAsrModelPack.MODEL_NAME} is missing or incomplete"
            else -> null
        }
        else -> "no native runtime yet"
    }
}
