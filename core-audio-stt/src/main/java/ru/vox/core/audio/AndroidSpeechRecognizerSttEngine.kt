package ru.vox.core.audio

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.suspendCancellableCoroutine
import ru.vox.core.debug.VoxDebugLog
import java.util.Locale
import kotlin.coroutines.resume

/**
 * Working fallback STT using the platform [SpeechRecognizer]
 * so the APK is testable before local ONNX weights are packaged.
 *
 * Always binds to an **external** RecognitionService (never this app's stub),
 * and all SpeechRecognizer calls run on the main thread.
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
    private var resolvedComponent: String? = null

    override suspend fun startListening(listener: SttListener) {
        activeListener = listener
        audioFocusController.requestExclusive()

        suspendCancellableCoroutine { cont ->
            mainHandler.post {
                destroyRecognizer()
                val speechRecognizer = createExternalRecognizer()
                if (speechRecognizer == null) {
                    audioFocusController.abandon()
                    val msg = "Распознавание речи недоступно на этом устройстве (нет внешнего RecognitionService)"
                    VoxDebugLog.e(TAG, msg)
                    listener.onError(msg)
                    if (cont.isActive) cont.resume(Unit)
                    return@post
                }
                recognizer = speechRecognizer
                VoxDebugLog.i(TAG, "startListening component=${resolvedComponent ?: "on-device/default"}")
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
                        val message = SpeechRecognizerErrors.toRussianMessage(error)
                        VoxDebugLog.e(TAG, "onError code=$error message=$message component=${resolvedComponent}")
                        listener.onError(message)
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
                            VoxDebugLog.i(TAG, "finalResult len=${text.length}")
                            listener.onFinalResult(text)
                        } else {
                            VoxDebugLog.w(TAG, "empty final result")
                            listener.onError("Пустой результат распознавания")
                        }
                        listener.onListeningStopped()
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val text = partialResults
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                        if (!text.isNullOrBlank()) {
                            VoxDebugLog.d(TAG, "partial len=${text.length}")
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
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.forLanguageTag(language).toLanguageTag())
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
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
            VoxDebugLog.d(TAG, "stopListening")
        }
    }

    override fun destroy() {
        mainHandler.post {
            destroyRecognizer()
            audioFocusController.abandon()
            activeListener = null
            VoxDebugLog.d(TAG, "destroy")
        }
    }

    private fun createExternalRecognizer(): SpeechRecognizer? {
        val candidates = queryRecognitionServices(context)
        val selected = RecognitionServiceSelector.select(context.packageName, candidates)
        if (selected != null) {
            resolvedComponent = selected.componentFlattened
            VoxDebugLog.i(TAG, "resolved RecognitionService=${selected.componentFlattened}")
            return runCatching {
                SpeechRecognizer.createSpeechRecognizer(
                    context,
                    ComponentName(selected.packageName, selected.className),
                )
            }.getOrNull()
        }

        // minSdk 31 (Android 12 / S): on-device recognizer API is always available to call.
        if (SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
            resolvedComponent = "on-device"
            VoxDebugLog.i(TAG, "falling back to on-device SpeechRecognizer")
            return runCatching {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            }.getOrNull()
        }

        // Last resort: only if recognition is available AND we somehow have no external service list.
        // Still avoid default createSpeechRecognizer when our package is the system default.
        if (candidates.any { RecognitionServiceSelector.isOwnPackage(context.packageName, it) } &&
            candidates.size == 1
        ) {
            VoxDebugLog.e(TAG, "only own RecognitionService present — refusing to bind")
            return null
        }

        if (SpeechRecognizer.isRecognitionAvailable(context) && candidates.isEmpty()) {
            // No queryable services (visibility) — try default; may still hit ERROR_CLIENT.
            resolvedComponent = "default-unresolved"
            VoxDebugLog.w(TAG, "no queryable RecognitionService; trying default createSpeechRecognizer")
            return runCatching { SpeechRecognizer.createSpeechRecognizer(context) }.getOrNull()
        }

        return null
    }

    private fun destroyRecognizer() {
        runCatching {
            recognizer?.cancel()
            recognizer?.destroy()
        }
        recognizer = null
    }

    companion object {
        private const val TAG = "STT"

        fun queryRecognitionServices(context: Context): List<RecognitionServiceSelector.ServiceCandidate> {
            val pm = context.packageManager
            val intent = Intent(RecognitionService.SERVICE_INTERFACE)
            val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentServices(intent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentServices(intent, 0)
            }
            return resolveInfos.mapNotNull { info ->
                val service = info.serviceInfo ?: return@mapNotNull null
                RecognitionServiceSelector.ServiceCandidate(
                    packageName = service.packageName,
                    className = service.name,
                )
            }
        }
    }
}
