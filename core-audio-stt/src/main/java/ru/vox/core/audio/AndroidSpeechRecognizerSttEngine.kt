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
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume

/**
 * Working fallback STT using the platform [SpeechRecognizer]
 * so the APK is testable before local ONNX weights are packaged.
 *
 * Always binds to an **external** RecognitionService (never this app's stub),
 * and all SpeechRecognizer calls run serialized on the main thread.
 *
 * On [SpeechRecognizer.ERROR_RECOGNIZER_BUSY],
 * [SpeechRecognizer.ERROR_SERVER_DISCONNECTED], or
 * [SpeechRecognizer.ERROR_CLIENT] at start: hard-reset
 * (`cancel` → `destroy` → null) then recreate and retry up to
 * [SttRetryPolicy.MAX_RETRIES] times with increasing delays.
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
    private val sessionGeneration = AtomicInteger(0)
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

        startListeningInternal(listener, retryCount = 0, sessionId = sessionGeneration.incrementAndGet())
    }

    private suspend fun startListeningInternal(
        listener: SttListener,
        retryCount: Int,
        sessionId: Int,
    ) {
        suspendCancellableCoroutine { cont ->
            mainHandler.post {
                if (sessionId != sessionGeneration.get()) {
                    if (cont.isActive) cont.resume(Unit)
                    return@post
                }
                // Always hard-reset before create/start — never reuse a BUSY instance.
                hardResetRecognizer(recordDestroyTime = false, reason = "before-start retry=$retryCount")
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
                    "startListening component=${resolvedComponent ?: "on-device/default"} " +
                        "retryCount=$retryCount",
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
                        if (sessionId != sessionGeneration.get()) {
                            if (cont.isActive) cont.resume(Unit)
                            return
                        }
                        val elapsed = SystemClock.elapsedRealtime() - startedAt
                        val message = SpeechRecognizerErrors.toRussianMessage(error)
                        VoxDebugLog.e(
                            TAG,
                            "onError code=$error message=$message component=$resolvedComponent " +
                                "elapsedMs=$elapsed retryCount=$retryCount",
                        )

                        if (SttRetryPolicy.shouldRetry(error, retryCount)) {
                            audioFocusController.abandon()
                            hardResetRecognizer(
                                recordDestroyTime = true,
                                reason = "recoverable-error-$error",
                            )
                            if (cont.isActive) cont.resume(Unit)
                            scheduleRecoverableRetry(listener, retryCount, sessionId, error)
                            return
                        }

                        listening = false
                        audioFocusController.abandon()
                        hardResetRecognizer(
                            recordDestroyTime = true,
                            reason = "fatal-error-$error",
                        )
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

                runCatching {
                    speechRecognizer.startListening(buildRecognizeIntent())
                }.onFailure { t ->
                    VoxDebugLog.e(TAG, "startListening threw: ${t.message}")
                    listening = false
                    audioFocusController.abandon()
                    hardResetRecognizer(recordDestroyTime = true, reason = "start-threw")
                    listener.onError("STT: не удалось начать распознавание (${t.message})")
                    listener.onListeningStopped()
                    if (cont.isActive) cont.resume(Unit)
                }
            }
            cont.invokeOnCancellation {
                stopListening()
            }
        }
    }

    private fun scheduleRecoverableRetry(
        listener: SttListener,
        retryCount: Int,
        sessionId: Int,
        errorCode: Int,
    ) {
        val nextAttempt = retryCount // 0-based index into delay table for the upcoming retry
        val delayMs = SttRetryPolicy.delayMsForRetryAttempt(nextAttempt)
        VoxDebugLog.i(
            TAG,
            "hard-reset + retry after error=$errorCode in ${delayMs}ms " +
                "(attempt ${retryCount + 1}/${SttRetryPolicy.MAX_RETRIES})",
        )
        mainHandler.postDelayed({
            if (sessionId != sessionGeneration.get()) return@postDelayed
            Thread {
                try {
                    kotlinx.coroutines.runBlocking {
                        if (sessionId != sessionGeneration.get()) return@runBlocking
                        audioFocusController.requestExclusive()
                        listening = true
                        startListeningInternal(
                            listener = listener,
                            retryCount = retryCount + 1,
                            sessionId = sessionId,
                        )
                    }
                } catch (t: Throwable) {
                    VoxDebugLog.e(TAG, "recoverable retry failed: ${t.message}")
                    listening = false
                    listener.onError(SpeechRecognizerErrors.toRussianMessage(errorCode))
                    listener.onListeningStopped()
                }
            }.start()
        }, delayMs)
    }

    override fun stopListening() {
        mainHandler.post {
            if (!listening && recognizer == null) {
                VoxDebugLog.d(TAG, "stopListening skipped (not listening)")
                return@post
            }
            listening = false
            // Prefer cancel over stopListening so the service fully releases.
            runCatching { recognizer?.cancel() }
            audioFocusController.abandon()
            activeListener?.onListeningStopped()
            VoxDebugLog.d(TAG, "stopListening")
        }
    }

    override fun destroy() {
        mainHandler.post {
            sessionGeneration.incrementAndGet()
            listening = false
            hardResetRecognizer(recordDestroyTime = true, reason = "destroy")
            audioFocusController.abandon()
            activeListener = null
            VoxDebugLog.d(TAG, "destroy")
        }
    }

    /**
     * Public hard reset for callers that start a fresh session after an error
     * («Слушать снова»). Always cancel+destroy regardless of [isListening].
     */
    fun hardReset(reason: String = "explicit") {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            sessionGeneration.incrementAndGet()
            listening = false
            hardResetRecognizer(recordDestroyTime = true, reason = reason)
            audioFocusController.abandon()
        } else {
            mainHandler.post {
                sessionGeneration.incrementAndGet()
                listening = false
                hardResetRecognizer(recordDestroyTime = true, reason = reason)
                audioFocusController.abandon()
            }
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

    /**
     * cancel() and destroy() in **separate** runCatching blocks so a cancel failure
     * never skips destroy — that was a root cause of ERROR_RECOGNIZER_BUSY sticky state.
     */
    private fun hardResetRecognizer(recordDestroyTime: Boolean, reason: String) {
        val had = recognizer != null
        val current = recognizer
        recognizer = null
        if (current != null) {
            runCatching { current.cancel() }
                .onFailure { VoxDebugLog.w(TAG, "cancel failed during hardReset($reason): ${it.message}") }
            runCatching { current.destroy() }
                .onFailure { VoxDebugLog.w(TAG, "destroy failed during hardReset($reason): ${it.message}") }
        }
        if (recordDestroyTime || had) {
            lastDestroyAtElapsed = SystemClock.elapsedRealtime()
        }
        if (had) {
            VoxDebugLog.i(TAG, "hardReset reason=$reason")
        }
    }

    private fun buildRecognizeIntent(): Intent =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.forLanguageTag(language).toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }

    companion object {
        private const val TAG = "STT"
        const val RESTART_DELAY_MS = 150L

        @Deprecated("Use SttRetryPolicy.RETRY_DELAY_MS_1", ReplaceWith("SttRetryPolicy.RETRY_DELAY_MS_1"))
        const val DISCONNECT_RETRY_DELAY_MS = SttRetryPolicy.RETRY_DELAY_MS_1

        @Deprecated("Recoverable errors retry regardless of window")
        const val DISCONNECT_RETRY_WINDOW_MS = 500L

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
