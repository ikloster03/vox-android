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
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import ru.vox.core.debug.VoxDebugLog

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
 *
 * On [SpeechRecognizer.ERROR_NO_MATCH] / language / server errors: rotate to the
 * next ranked [RecognitionService] (Google Speech Services before AiAi).
 *
 * @param preferredRecognitionService optional flattened `package/class` (or package)
 *        from settings; blank/null = automatic ranking.
 */
class AndroidSpeechRecognizerSttEngine(
    private val context: Context,
    private val audioFocusController: AudioFocusController = AudioFocusController(context),
    private val language: String = "ru-RU",
    private val preferredRecognitionService: String? = null,
) : SttEngine {

    override val id: String = "android-speech-recognizer"

    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var activeListener: SttListener? = null
    private var resolvedComponent: String? = null
    private var lastDestroyAtElapsed: Long = 0L
    private val sessionGeneration = AtomicInteger(0)
    private var rankedCandidates: List<RecognitionServiceSelector.ServiceCandidate> = emptyList()
    private val failedComponents = linkedSetOf<String>()
    private var candidatesLogged = false

    @Volatile
    private var listening: Boolean = false

    /** Engine-owned retries — never block the main looper with runBlocking. */
    private val engineJob = SupervisorJob()
    private val engineScope = CoroutineScope(engineJob + Dispatchers.Main.immediate)
    private var retryJob: Job? = null

    override val isListening: Boolean
        get() = listening

    override suspend fun startListening(listener: SttListener) {
        withContext(Dispatchers.Main.immediate) {
            if (!engineJob.isActive) return@withContext
            invalidateSessionRetries()
            val sessionId = sessionGeneration.get()
            activeListener = listener
            listening = true
            failedComponents.clear()
            try {
                val sinceDestroy = SystemClock.elapsedRealtime() - lastDestroyAtElapsed
                if (lastDestroyAtElapsed > 0L && sinceDestroy < RESTART_DELAY_MS) {
                    delay(RESTART_DELAY_MS - sinceDestroy)
                }
                if (sessionId != sessionGeneration.get()) return@withContext
                val focusGranted = audioFocusController.requestExclusive()
                VoxDebugLog.i(TAG, "audioFocus granted=$focusGranted")
                startListeningInternal(listener, retryCount = 0, sessionId = sessionId)
            } catch (cancelled: CancellationException) {
                stopSession(sessionId)
                throw cancelled
            }
        }
    }

    private suspend fun startListeningInternal(
        listener: SttListener,
        retryCount: Int,
        sessionId: Int,
    ) {
        suspendCancellableCoroutine { cont ->
            mainHandler.post {
                if (!cont.isActive || sessionId != sessionGeneration.get()) {
                    if (cont.isActive) cont.resume(Unit)
                    return@post
                }
                // Always hard-reset before create/start — never reuse a BUSY instance.
                hardResetRecognizer(
                    recordDestroyTime = false,
                    reason = "before-start retry=$retryCount",
                )
                val speechRecognizer = createExternalRecognizer()
                if (speechRecognizer == null) {
                    listening = false
                    audioFocusController.abandon()
                    val msg = "Распознавание речи недоступно на этом устройстве " +
                        "(нет внешнего RecognitionService)"
                    VoxDebugLog.e(TAG, msg)
                    listener.onError(msg)
                    if (cont.isActive) cont.resume(Unit)
                    return@post
                }
                recognizer = speechRecognizer
                val startedAt = SystemClock.elapsedRealtime()
                val rms = RmsStats()
                var readyForSpeech = false
                var beginningOfSpeech = false
                var endOfSpeech = false
                VoxDebugLog.i(
                    TAG,
                    "startListening component=${resolvedComponent ?: "on-device/default"} " +
                        "retryCount=$retryCount failedServices=${failedComponents.size}",
                )
                speechRecognizer.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        if (sessionId != sessionGeneration.get()) {
                            VoxDebugLog.d(
                                TAG,
                                "drop late result kind=onReadyForSpeech session=$sessionId",
                            )
                            if (cont.isActive) cont.resume(Unit)
                            return
                        }
                        readyForSpeech = true
                        VoxDebugLog.i(TAG, "onReadyForSpeech component=$resolvedComponent")
                        listener.onListeningStarted()
                        if (cont.isActive) cont.resume(Unit)
                    }

                    override fun onBeginningOfSpeech() {
                        if (sessionId != sessionGeneration.get()) {
                            VoxDebugLog.d(
                                TAG,
                                "drop late result kind=onBeginningOfSpeech session=$sessionId",
                            )
                            return
                        }
                        beginningOfSpeech = true
                        VoxDebugLog.i(TAG, "onBeginningOfSpeech component=$resolvedComponent")
                    }

                    override fun onRmsChanged(rmsdB: Float) {
                        rms.sample(rmsdB)
                    }

                    override fun onBufferReceived(buffer: ByteArray?) = Unit

                    override fun onEndOfSpeech() {
                        if (sessionId != sessionGeneration.get()) {
                            VoxDebugLog.d(
                                TAG,
                                "drop late result kind=onEndOfSpeech session=$sessionId",
                            )
                            return
                        }
                        endOfSpeech = true
                        VoxDebugLog.i(TAG, "onEndOfSpeech component=$resolvedComponent")
                        listener.onListeningStopped()
                    }

                    override fun onError(error: Int) {
                        if (sessionId != sessionGeneration.get()) {
                            VoxDebugLog.d(TAG, "drop late result kind=onError session=$sessionId")
                            if (cont.isActive) cont.resume(Unit)
                            return
                        }
                        val elapsed = SystemClock.elapsedRealtime() - startedAt
                        val message = SpeechRecognizerErrors.toRussianMessage(error)
                        VoxDebugLog.e(
                            TAG,
                            "onError code=$error message=$message component=$resolvedComponent " +
                                "elapsedMs=$elapsed retryCount=$retryCount " +
                                "ready=$readyForSpeech beginning=$beginningOfSpeech " +
                                "end=$endOfSpeech " +
                                rms.summary(),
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

                        val current = resolvedComponent
                        if (current != null &&
                            SttRetryPolicy.shouldRotateService(
                                error,
                                remainingAlternatives(current),
                            )
                        ) {
                            failedComponents.add(current)
                            audioFocusController.abandon()
                            hardResetRecognizer(
                                recordDestroyTime = true,
                                reason = "rotate-after-error-$error",
                            )
                            if (cont.isActive) cont.resume(Unit)
                            scheduleServiceRotation(listener, sessionId, error, current)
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
                        if (sessionId != sessionGeneration.get()) {
                            VoxDebugLog.d(TAG, "drop late result kind=onResults session=$sessionId")
                            if (cont.isActive) cont.resume(Unit)
                            return
                        }
                        listening = false
                        audioFocusController.abandon()
                        val text = results
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            .orEmpty()
                        if (text.isNotBlank()) {
                            VoxDebugLog.i(
                                TAG,
                                "finalResult len=${text.length} component=$resolvedComponent " +
                                    "ready=$readyForSpeech beginning=$beginningOfSpeech " +
                                    rms.summary(),
                            )
                            listener.onFinalResult(text)
                        } else {
                            VoxDebugLog.w(
                                TAG,
                                "empty final result component=$resolvedComponent ${rms.summary()}",
                            )
                            listener.onError("Пустой результат распознавания")
                        }
                        listener.onListeningStopped()
                        if (cont.isActive) cont.resume(Unit)
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        if (sessionId != sessionGeneration.get()) {
                            VoxDebugLog.d(
                                TAG,
                                "drop late result kind=onPartialResults session=$sessionId",
                            )
                            return
                        }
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
        }
    }

    private fun remainingAlternatives(currentComponent: String): Int =
        rankedCandidates.count { candidate ->
            val flat = candidate.componentFlattened
            !flat.equals(currentComponent, ignoreCase = true) &&
                failedComponents.none { it.equals(flat, ignoreCase = true) }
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
        launchRetry(sessionId, errorCode, delayMs) {
            audioFocusController.requestExclusive()
            listening = true
            startListeningInternal(
                listener = listener,
                retryCount = retryCount + 1,
                sessionId = sessionId,
            )
        }
    }

    private fun scheduleServiceRotation(
        listener: SttListener,
        sessionId: Int,
        errorCode: Int,
        failedComponent: String,
    ) {
        VoxDebugLog.i(
            TAG,
            "rotating RecognitionService after error=$errorCode " +
                "failed=$failedComponent remaining=${remainingAlternatives(failedComponent)} " +
                "in ${SttRetryPolicy.SERVICE_ROTATION_DELAY_MS}ms",
        )
        launchRetry(sessionId, errorCode, SttRetryPolicy.SERVICE_ROTATION_DELAY_MS) {
            audioFocusController.requestExclusive()
            listening = true
            // Reset same-service retry counter; this is a fresh service attempt.
            startListeningInternal(
                listener = listener,
                retryCount = 0,
                sessionId = sessionId,
            )
        }
    }

    /**
     * Non-blocking retry path: generation check only — never [kotlinx.coroutines.runBlocking]
     * on the main looper.
     */
    private fun launchRetry(
        sessionId: Int,
        errorCode: Int,
        delayMs: Long,
        block: suspend () -> Unit,
    ) {
        if (sessionId != sessionGeneration.get()) return
        retryJob?.cancel()
        retryJob = engineScope.launch {
            delay(delayMs)
            if (sessionId != sessionGeneration.get()) return@launch
            try {
                block()
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                if (sessionId != sessionGeneration.get()) return@launch
                audioFocusController.abandon()
                VoxDebugLog.e(TAG, "retry failed error=$errorCode: ${t.message}")
                listening = false
                activeListener?.onError(SpeechRecognizerErrors.toRussianMessage(errorCode))
                activeListener?.onListeningStopped()
            }
        }
    }

    private fun invalidateSessionRetries() {
        sessionGeneration.incrementAndGet()
        retryJob?.cancel()
        retryJob = null
    }

    override fun stopListening() {
        val sessionId = sessionGeneration.get()
        if (Looper.myLooper() == Looper.getMainLooper()) {
            stopSession(sessionId)
        } else {
            mainHandler.post { stopSession(sessionId) }
        }
    }

    private fun stopSession(sessionId: Int) {
        if (sessionId != sessionGeneration.get()) return
        invalidateSessionRetries()
        listening = false
        val previous = activeListener
        activeListener = null
        runCatching { recognizer?.cancel() }
        audioFocusController.abandon()
        previous?.onListeningStopped()
        VoxDebugLog.i(TAG, "stop reason=stopListening")
    }

    override fun destroy() {
        mainHandler.post {
            invalidateSessionRetries()
            listening = false
            hardResetRecognizer(recordDestroyTime = true, reason = "destroy")
            audioFocusController.abandon()
            activeListener = null
            engineJob.cancel()
            VoxDebugLog.i(TAG, "destroy")
        }
    }

    /**
     * Public hard reset for callers that start a fresh session after an error
     * («Слушать снова»). Always cancel+destroy regardless of [isListening].
     */
    override fun hardReset(reason: String) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            invalidateSessionRetries()
            listening = false
            activeListener = null
            failedComponents.clear()
            hardResetRecognizer(recordDestroyTime = true, reason = reason)
            audioFocusController.abandon()
        } else {
            mainHandler.post {
                invalidateSessionRetries()
                listening = false
                activeListener = null
                failedComponents.clear()
                hardResetRecognizer(recordDestroyTime = true, reason = reason)
                audioFocusController.abandon()
            }
        }
    }

    private fun createExternalRecognizer(): SpeechRecognizer? {
        val candidates = queryRecognitionServices(context)
        rankedCandidates = RecognitionServiceSelector.rank(
            ownPackage = context.packageName,
            candidates = candidates,
            preferredComponentFlattened = preferredRecognitionService,
        )
        logCandidatesOnce(rankedCandidates)

        val next = rankedCandidates.firstOrNull { candidate ->
            failedComponents.none { it.equals(candidate.componentFlattened, ignoreCase = true) }
        }
        if (next != null) {
            resolvedComponent = next.componentFlattened
            VoxDebugLog.i(
                TAG,
                "resolved RecognitionService=${next.componentFlattened} " +
                    "label=${RecognitionServiceSelector.friendlyLabel(next)}",
            )
            val created = runCatching {
                SpeechRecognizer.createSpeechRecognizer(
                    context,
                    ComponentName(next.packageName, next.className),
                )
            }.onFailure { t ->
                VoxDebugLog.e(
                    TAG,
                    "createSpeechRecognizer failed for ${next.componentFlattened}: ${t.message}",
                )
            }.getOrNull()
            if (created != null) return created
            failedComponents.add(next.componentFlattened)
            // Try remaining ranked services once create fails.
            for (alt in rankedCandidates) {
                if (failedComponents.any {
                        it.equals(alt.componentFlattened, ignoreCase = true)
                    }
                ) {
                    continue
                }
                val altCreated = runCatching {
                    SpeechRecognizer.createSpeechRecognizer(
                        context,
                        ComponentName(alt.packageName, alt.className),
                    )
                }.getOrNull()
                if (altCreated != null) {
                    resolvedComponent = alt.componentFlattened
                    VoxDebugLog.i(
                        TAG,
                        "resolved RecognitionService=${alt.componentFlattened} (create-fallback)",
                    )
                    return altCreated
                }
                failedComponents.add(alt.componentFlattened)
            }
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
            VoxDebugLog.w(
                TAG,
                "no queryable RecognitionService; trying default createSpeechRecognizer",
            )
            return runCatching { SpeechRecognizer.createSpeechRecognizer(context) }.getOrNull()
        }

        return null
    }

    private fun logCandidatesOnce(ranked: List<RecognitionServiceSelector.ServiceCandidate>) {
        if (candidatesLogged) return
        candidatesLogged = true
        if (ranked.isEmpty()) {
            VoxDebugLog.w(TAG, "RecognitionService candidates: (none external)")
            return
        }
        val list = ranked.joinToString(separator = " | ") { c ->
            "${RecognitionServiceSelector.friendlyLabel(c)}=${c.componentFlattened}"
        }
        VoxDebugLog.i(TAG, "RecognitionService candidates (${ranked.size}): $list")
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
                .onFailure {
                    VoxDebugLog.w(TAG, "cancel failed during hardReset($reason): ${it.message}")
                }
            runCatching { current.destroy() }
                .onFailure {
                    VoxDebugLog.w(TAG, "destroy failed during hardReset($reason): ${it.message}")
                }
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
            val langTag = Locale.forLanguageTag(language).toLanguageTag()
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, langTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            // Prefer online when available — AiAi offline RU packs are often missing on HyperOS.
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false)
        }

    private class RmsStats {
        var samples: Int = 0
            private set
        var minDb: Float = Float.POSITIVE_INFINITY
            private set
        var maxDb: Float = Float.NEGATIVE_INFINITY
            private set

        fun sample(rmsdB: Float) {
            if (!rmsdB.isFinite()) return
            samples += 1
            minDb = min(minDb, rmsdB)
            maxDb = max(maxDb, rmsdB)
        }

        fun summary(): String {
            if (samples == 0) return "rmsSamples=0"
            return "rmsSamples=$samples rmsMin=${"%.1f".format(
                minDb,
            )} rmsMax=${"%.1f".format(maxDb)}"
        }
    }

    companion object {
        private const val TAG = "STT"
        const val RESTART_DELAY_MS = 150L

        @Deprecated(
            "Use SttRetryPolicy.RETRY_DELAY_MS_1",
            ReplaceWith("SttRetryPolicy.RETRY_DELAY_MS_1"),
        )
        const val DISCONNECT_RETRY_DELAY_MS = SttRetryPolicy.RETRY_DELAY_MS_1

        @Deprecated("Recoverable errors retry regardless of window")
        const val DISCONNECT_RETRY_WINDOW_MS = 500L

        fun queryRecognitionServices(
            context: Context,
        ): List<RecognitionServiceSelector.ServiceCandidate> {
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
