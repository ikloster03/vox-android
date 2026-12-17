package ru.vox.core.audio

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Locale
import kotlin.coroutines.resume

/**
 * Working fallback STT using the platform [SpeechRecognizer]
 * so the APK is testable before local ONNX weights are packaged.
 */
class AndroidSpeechRecognizerSttEngine(
    private val context: Context,
    private val audioFocusController: AudioFocusController = AudioFocusController(context),
    private val language: String = "ru-RU",
) : SttEngine {

    override val id: String = "android-speech-recognizer"

    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var activeListener: SttListener? = null

    override suspend fun startListening(listener: SttListener) {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            listener.onError("Распознавание речи недоступно на этом устройстве")
            return
        }
        activeListener = listener
        audioFocusController.requestExclusive()

        suspendCancellableCoroutine { cont ->
            mainHandler.post {
                destroyRecognizer()
                val speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context)
                recognizer = speechRecognizer
                speechRecognizer.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        listener.onListeningStarted()
                        if (cont.isActive) cont.resume(Unit)
                    }

                    override fun onBeginningOfSpeech() = Unit
                    override fun onRmsChanged(rmsdB: Float) = Unit
                    override fun onBufferReceived(buffer: ByteArray?) = Unit
                    override fun onEndOfSpeech() {
                        listener.onListeningStopped()
                    }

                    override fun onError(error: Int) {
                        audioFocusController.abandon()
                        listener.onError("STT error code=$error")
                        listener.onListeningStopped()
                        if (cont.isActive) cont.resume(Unit)
                    }

                    override fun onResults(results: Bundle?) {
                        audioFocusController.abandon()
                        val text = results
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            .orEmpty()
                        if (text.isNotBlank()) {
                            listener.onFinalResult(text)
                        } else {
                            listener.onError("Пустой результат распознавания")
                        }
                        listener.onListeningStopped()
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val text = partialResults
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                        if (!text.isNullOrBlank()) {
                            listener.onPartialResult(text)
                        }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                    )
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                    // Prefer the device locale when language tag is unsupported.
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.forLanguageTag(language).toLanguageTag())
                }
                speechRecognizer.startListening(intent)
            }
            cont.invokeOnCancellation {
                stopListening()
            }
        }
    }

    override fun stopListening() {
        mainHandler.post {
            recognizer?.stopListening()
            audioFocusController.abandon()
            activeListener?.onListeningStopped()
        }
    }

    override fun destroy() {
        mainHandler.post {
            destroyRecognizer()
            audioFocusController.abandon()
            activeListener = null
        }
    }

    private fun destroyRecognizer() {
        runCatching {
            recognizer?.cancel()
            recognizer?.destroy()
        }
        recognizer = null
    }
}
