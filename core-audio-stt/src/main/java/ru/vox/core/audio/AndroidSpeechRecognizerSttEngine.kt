package ru.vox.core.audio

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.delay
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
 *
 * After [destroy], waits [RESTART_DELAY_MS] before creating a new recognizer.
 * On first [SpeechRecognizer.ERROR_SERVER_DISCONNECTED] within [DISCONNECT_RETRY_WINDOW_MS],
 * automatically retries once after [DISCONNECT_RETRY_DELAY_MS].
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
    private var lastDestroyAtElapsed: Long = 0L
    @Volatile
    private var listening: Boolean = false

    override val isListening: Boolean
        get() = listening

    override suspend fun startListening(listener: SttListener) {
        activeListener = listener
        listening = true
        audioFocusController.requestExclusive()

        val sinceDestroy = SystemClock.elapsedRealtime() - lastDestroyAtElapsed
        if (lastDestroyAtElapsed > 0L && sinceDestroy < RESTART_DELAY_MS) {
            delay(RESTART_DELAY_MS - sinceDestroy)
        }

        startListeningInternal(listener, isRetry = false)
    }

    private suspend fun startListeningInternal(listener: SttListener, isRetry: Boolean) {
        suspendCancellableCoroutine { cont ->
            mainHandler.post {
                destroyRecognizer(recordDestroyTime = false)
                val speechRecognizer = createExternalRecognizer()
                if (speechRecognizer == null) {
                    listening = false
                    audioFocusController.abandon()
                    val msg = "Распознавание речи недоступно на этом устройстве (нет внешнего RecognitionService)"
                    VoxDebugLog.e(TAG, msg)
                    listener.onError(msg)
                    if (cont.isActive) cont.resume(Unit)
                    return@post
                }
                recognizer = speechRecognizer
                val startedAt = SystemClock.elapsedRealtime()
                VoxDebugLog.i(
                    TAG,
                    "startListening component=${resolvedComponent ?: "on-device/default"} retry=$isRetry",
                )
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
                        val elapsed = SystemClock.elapsedRealtime() - startedAt
                        val message = SpeechRecognizerErrors.toRussianMessage(error)
                        VoxDebugLog.e(
                            TAG,
                            "onError code=$error message=$message component=$resolvedComponent " +
                                "elapsedMs=$elapsed retry=$isRetry",
                        )

                        val shouldRetry =
                            !isRetry &&
                                error == SpeechRecognizer.ERROR_SERVER_DISCONNECTED &&
                                elapsed <= DISCONNECT_RETRY_WINDOW_MS

                        if (shouldRetry) {
                            audioFocusController.abandon()
                            destroyRecognizer(recordDestroyTime = true)
                            if (cont.isActive) cont.resume(Unit)
                            mainHandler.postDelayed({
                                // Fire-and-forget retry; coroutine already resumed.
                                // Listener callbacks still go to the same SttListener.
                            }, DISCONNECT_RETRY_DELAY_MS)
                            // Schedule suspend retry via a dedicated path:
                            scheduleDisconnectRetry(listener)
                            return
                        }

                        listening = false
                        audioFocusController.abandon()
                        listener.onError(message)
                        listener.onListeningStopped()
                        if (cont.isActive) cont.resume(Unit)
                    }

                    override fun onResults(results: Bundle?) {
                        listening = false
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

    private fun scheduleDisconnectRetry(listener: SttListener) {
        VoxDebugLog.i(TAG, "retrying after ERROR_SERVER_DISCONNECTED in ${DISCONNECT_RETRY_DELAY_MS}ms")
        mainHandler.postDelayed({
            // Launch a blocking-free retry on a background coroutine via main thread start.
            // We cannot suspend here; use a one-shot thread helper.
            Thread {
                try {
                    kotlinx.coroutines.runBlocking {
                        audioFocusController.requestExclusive()
                        startListeningInternal(listener, isRetry = true)
                    }
                } catch (t: Throwable) {
                    VoxDebugLog.e(TAG, "disconnect retry failed: ${t.message}")
                    listener.onError(SpeechRecognizerErrors.toRussianMessage(SpeechRecognizer.ERROR_SERVER_DISCONNECTED))
                    listener.onListeningStopped()
                }
            }.start()
        }, DISCONNECT_RETRY_DELAY_MS)
    }

    override fun stopListening() {
        if (!listening && recognizer == null) {
            VoxDebugLog.d(TAG, "stopListening skipped (not listening)")
            return
        }
        mainHandler.post {
            if (!listening && recognizer == null) return@post
            listening = false
            runCatching { recognizer?.stopListening() }
            audioFocusController.abandon()
            activeListener?.onListeningStopped()
            VoxDebugLog.d(TAG, "stopListening")
        }
    }

    override fun destroy() {
        mainHandler.post {
            listening = false
            destroyRecognizer(recordDestroyTime = true)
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

        if (SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
            resolvedComponent = "on-device"
            VoxDebugLog.i(TAG, "falling back to on-device SpeechRecognizer")
            return runCatching {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            }.getOrNull()
        }

        if (candidates.any { RecognitionServiceSelector.isOwnPackage(context.packageName, it) } &&
            candidates.size == 1
        ) {
            VoxDebugLog.e(TAG, "only own RecognitionService present — refusing to bind")
            return null
        }

        if (SpeechRecognizer.isRecognitionAvailable(context) && candidates.isEmpty()) {
            resolvedComponent = "default-unresolved"
            VoxDebugLog.w(TAG, "no queryable RecognitionService; trying default createSpeechRecognizer")
            return runCatching { SpeechRecognizer.createSpeechRecognizer(context) }.getOrNull()
        }

        return null
    }

    private fun destroyRecognizer(recordDestroyTime: Boolean) {
        runCatching {
            recognizer?.cancel()
            recognizer?.destroy()
        }
        recognizer = null
        if (recordDestroyTime) {
            lastDestroyAtElapsed = SystemClock.elapsedRealtime()
        }
    }

    companion object {
        private const val TAG = "STT"
        const val RESTART_DELAY_MS = 150L
        const val DISCONNECT_RETRY_WINDOW_MS = 500L
        const val DISCONNECT_RETRY_DELAY_MS = 250L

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
