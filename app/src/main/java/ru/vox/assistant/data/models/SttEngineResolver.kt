package ru.vox.assistant.data.models

import ru.vox.core.debug.VoxDebugLog

/**
 * Resolves which STT backend is actually runnable.
 *
 * Local Whisper / GigaAM weights may be downloaded, but the native sherpa-onnx /
 * whisper.cpp runtime is not packaged yet — always fall back to Android SpeechRecognizer.
 */
object SttEngineResolver {

    const val TAG = "SttResolver"

    /** True only when a downloaded on-device STT model can actually run inference. */
    fun isOnDeviceSttRuntimeReady(): Boolean = false

    fun isSelectableAsActiveStt(modelId: String): Boolean =
        modelId == ModelCatalog.SYSTEM_STT_ID || isOnDeviceSttRuntimeReady()

    /**
     * Ensures preferences point at a working STT engine.
     * Returns the effective engine id (always [ModelCatalog.SYSTEM_STT_ID] until
     * on-device runtime ships).
     */
    fun resolveActiveSttModelId(preferences: ModelPrefs): String {
        val requested = preferences.activeSttModelId
        if (isSelectableAsActiveStt(requested)) {
            return requested
        }
        VoxDebugLog.w(
            TAG,
            "active STT '$requested' has no native runtime yet — " +
                "falling back to ${ModelCatalog.SYSTEM_STT_ID}",
        )
        preferences.activeSttModelId = ModelCatalog.SYSTEM_STT_ID
        return ModelCatalog.SYSTEM_STT_ID
    }
}
