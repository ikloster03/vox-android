package ru.vox.core.audio

import android.content.Context

/**
 * Scaffold for on-device STT with sherpa-onnx:
 * Parakeet Ultra INT8 / GigaAM v3 INT8 + Silero VAD.
 *
 * Wire JNI / AAR assets here when model files are bundled under assets/.
 * Until then, prefer [AndroidSpeechRecognizerSttEngine].
 */
class SherpaOnnxSttEngine(
    private val context: Context,
    private val audioFocusController: AudioFocusController = AudioFocusController(context),
    private val modelAssetDir: String = "sherpa-onnx/parakeet-ultra-int8",
    private val vadAssetPath: String = "sherpa-onnx/silero-vad.onnx",
) : SttEngine {

    override val id: String = "sherpa-onnx"

    @Volatile
    var modelsLoaded: Boolean = false
        private set

    /**
     * Placeholder for loading ONNX encoder/decoder/joiner + VAD from assets.
     * Returns false until native bindings and weights are present.
     */
    fun loadModels(): Boolean {
        val assetManager = context.assets
        val available = runCatching {
            assetManager.list(modelAssetDir)?.isNotEmpty() == true &&
                assetManager.open(vadAssetPath).use { true }
        }.getOrDefault(false)
        modelsLoaded = available
        return available
    }

    override suspend fun startListening(listener: SttListener) {
        if (!modelsLoaded && !loadModels()) {
            listener.onError(
                "Sherpa-ONNX модели не найдены ($modelAssetDir). " +
                    "Используйте Android SpeechRecognizer или положите INT8 веса в assets.",
            )
            return
        }
        audioFocusController.requestExclusive()
        listener.onListeningStarted()
        // TODO: open AudioRecord (16 kHz mono), run Silero VAD, decode with Parakeet/GigaAM.
        listener.onError("Sherpa-ONNX JNI ещё не подключён — scaffold готов к интеграции")
        audioFocusController.abandon()
        listener.onListeningStopped()
    }

    override fun stopListening() {
        audioFocusController.abandon()
    }

    override fun destroy() {
        stopListening()
        modelsLoaded = false
    }
}
