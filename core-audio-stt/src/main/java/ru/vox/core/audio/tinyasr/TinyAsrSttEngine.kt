package ru.vox.core.audio.tinyasr

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.SpeechRecognizer
import java.util.Locale
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import ru.vox.core.audio.SpeechRecognizerErrors
import ru.vox.core.audio.SttEngine
import ru.vox.core.audio.SttListener
import ru.vox.core.debug.VoxDebugLog

/**
 * On-device STT on TinyASR. Each [startListening] captures exactly one utterance.
 *
 * One worker thread owns the microphone, the native session and the model lease of a run and
 * frees them in `finally` before the terminal callback. [stopListening] invalidates the run and
 * stops recording at once; callbacks of an invalidated run are dropped.
 *
 * @param onModelUnavailable called on the callback thread when the model or session cannot be
 *   opened and the microphone is already released, so the caller can fall back.
 */
class TinyAsrSttEngine internal constructor(
    private val files: TinyAsrModelFiles,
    private val language: String,
    private val holder: TinyAsrModelHolder,
    private val focus: TinyAsrFocus,
    private val openCapture: () -> TinyAsrCapture,
    private val worker: Executor,
    private val post: (() -> Unit) -> Unit,
    private val limits: TinyAsrUtterance.Limits = TinyAsrUtterance.Limits(),
    private val onModelUnavailable: ((SttListener) -> Unit)? = null,
) : SttEngine {

    constructor(
        context: Context,
        files: TinyAsrModelFiles,
        languageTag: String,
        onModelUnavailable: ((SttListener) -> Unit)? = null,
    ) : this(
        files = files,
        language = sessionLanguage(languageTag),
        holder = TinyAsrModelHolder.shared,
        focus = ExclusiveTinyAsrFocus(context.applicationContext),
        openCapture = ::AudioRecordCapture,
        worker = sharedWorker,
        post = mainPoster(),
        onModelUnavailable = onModelUnavailable,
    )

    override val id: String = ENGINE_ID

    private enum class Stage { MODEL, AUDIO, DECODE }

    private sealed interface Outcome {
        data class Text(val text: String) : Outcome
        data class Failure(val message: String, val modelUnavailable: Boolean = false) : Outcome
    }

    private class Run(val id: Int, val listener: SttListener, val onStarted: () -> Unit) {
        @Volatile
        var cancelled = false
        var capture: TinyAsrCapture? = null
        var holdsFocus = false
    }

    private val lock = Any()
    private var nextRunId = 0

    /** The run whose callbacks may still be delivered. */
    @Volatile
    private var activeRun: Run? = null

    override val isListening: Boolean
        get() = activeRun != null

    /** Returns once capture is running, like the system engine; results arrive via [listener]. */
    override suspend fun startListening(listener: SttListener) {
        invalidate("restart")
        suspendCancellableCoroutine { cont ->
            val run = synchronized(lock) {
                Run(++nextRunId, listener) { if (cont.isActive) cont.resume(Unit) }
                    .also { activeRun = it }
            }
            cont.invokeOnCancellation { invalidate("cancel", only = run) }
            VoxDebugLog.i(TAG, "startListening session=${run.id} lang=$language model=${files.modelName}")
            worker.execute { recognize(run) }
        }
    }

    override fun stopListening() {
        val run = invalidate("stopListening") ?: return
        post { run.listener.onListeningStopped() }
    }

    override fun destroy() {
        invalidate("destroy")
        VoxDebugLog.i(TAG, "STT: destroy")
    }

    override fun hardReset(reason: String) {
        invalidate("hardReset:$reason")
    }

    private fun invalidate(reason: String, only: Run? = null): Run? {
        val run = synchronized(lock) {
            val current = activeRun ?: return null
            if (only != null && only !== current) return null
            activeRun = null
            current.cancelled = true
            current.capture?.stop()
            abandonFocus(current)
            current
        }
        VoxDebugLog.i(TAG, "STT: stop reason=$reason session=${run.id}")
        run.onStarted()
        return run
    }

    private fun abandonFocus(run: Run) {
        if (run.holdsFocus) {
            run.holdsFocus = false
            focus.abandon()
        }
    }

    private fun recognize(run: Run) {
        val backend = holder.backend
        var lease: TinyAsrModelHolder.Lease? = null
        var session = 0L
        var capture: TinyAsrCapture? = null
        var stage = Stage.AUDIO
        var outcome: Outcome? = null
        val stats = Stats()
        try {
            if (run.cancelled) return
            val mic = openCapture()
            capture = mic
            synchronized(lock) {
                if (run.cancelled) return
                run.capture = mic
                val granted = focus.request()
                VoxDebugLog.i(TAG, "audioFocus granted=$granted")
                run.holdsFocus = true
                mic.start()
            }
            deliver(run, "started") { run.listener.onListeningStarted() }
            run.onStarted()

            // Recording starts first so speech during a cold model load stays in the buffer.
            stage = Stage.MODEL
            val loadStart = nowMs()
            val held = holder.acquire(files)
            lease = held
            if (run.cancelled) return
            session = backend.newSession(held.handle, language, BEAM)
            stats.prepareMs = nowMs() - loadStart

            val utterance = TinyAsrUtterance(limits)
            val shorts = ShortArray(TINYASR_CHUNK_SAMPLES)
            val pcm = FloatArray(TINYASR_CHUNK_SAMPLES)
            var shown = ""
            var end: TinyAsrUtterance.End? = null
            while (end == null) {
                stage = Stage.AUDIO
                val read = mic.read(shorts)
                if (run.cancelled) return
                if (read <= 0) throw TinyAsrException("audio_read_failed", "code=$read")
                for (i in 0 until read) pcm[i] = shorts[i] / 32768f
                val before = stats.samples * 1000L / TINYASR_SAMPLE_RATE
                stats.samples += read

                stage = Stage.DECODE
                val pushedAt = System.nanoTime()
                val events = TinyAsrEventParser.parse(backend.push(session, pcm, read))
                stats.decodeNanos += System.nanoTime() - pushedAt
                end = utterance.accept(events, stats.samples * 1000L / TINYASR_SAMPLE_RATE - before)

                val text = utterance.text
                if (text.isNotBlank() && text != shown) {
                    shown = text
                    stats.partials++
                    VoxDebugLog.d(TAG, "partial len=${text.length}")
                    deliver(run, "partial") { run.listener.onPartialResult(text) }
                }
            }
            if (run.cancelled) return

            // End of speech: the microphone is off before the closing full-context pass.
            releaseCapture(run, mic)
            capture = null
            deliver(run, "endOfSpeech") { run.listener.onListeningStopped() }
            VoxDebugLog.i(
                TAG,
                "onEndOfSpeech reason=$end eou=${utterance.lastEndOfTurnProbability ?: "n/a"}",
            )

            val finishAt = System.nanoTime()
            val transcript = utterance.finish(TinyAsrEventParser.parse(backend.finish(session)))
            val finishNanos = System.nanoTime() - finishAt
            stats.decodeNanos += finishNanos
            stats.finishMs = finishNanos / 1_000_000
            outcome = if (transcript.any { it.isLetterOrDigit() }) {
                Outcome.Text(transcript)
            } else {
                val code = if (utterance.heardSpeech) {
                    SpeechRecognizer.ERROR_NO_MATCH
                } else {
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                }
                Outcome.Failure(SpeechRecognizerErrors.toRussianMessage(code))
            }
        } catch (t: Throwable) {
            VoxDebugLog.e(TAG, "session=${run.id} failed stage=$stage: ${t.stackTraceToString()}")
            outcome = failureFor(stage, t)
        } finally {
            capture?.let { mic -> cleanup("capture") { releaseCapture(run, mic) } }
            synchronized(lock) { cleanup("focus") { abandonFocus(run) } }
            if (session != 0L) cleanup("session") { backend.freeSession(session) }
            lease?.let { held -> cleanup("lease") { held.close() } }
            if (outcome != null) complete(run, outcome, stats)
            run.onStarted()
        }
    }

    private fun releaseCapture(run: Run, capture: TinyAsrCapture) {
        synchronized(lock) { run.capture = null }
        capture.release()
    }

    private fun failureFor(stage: Stage, t: Throwable): Outcome.Failure {
        val message = when {
            t is SecurityException ->
                SpeechRecognizerErrors.toRussianMessage(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS)
            stage == Stage.AUDIO -> SpeechRecognizerErrors.toRussianMessage(SpeechRecognizer.ERROR_AUDIO)
            language == "en" -> "On-device recognition (TinyASR) failed. Try again or delete and re-download the model."
            else -> "Ошибка распознавания на устройстве (TinyASR). Повторите или скачайте модель заново."
        }
        return Outcome.Failure(message, modelUnavailable = stage == Stage.MODEL)
    }

    private fun complete(run: Run, outcome: Outcome, stats: Stats) {
        if (run.cancelled) {
            VoxDebugLog.i(TAG, "drop late result kind=result session=${run.id} $stats")
            return
        }
        when (outcome) {
            is Outcome.Text -> VoxDebugLog.i(TAG, "finalResult len=${outcome.text.length} $stats")
            is Outcome.Failure -> VoxDebugLog.w(TAG, "onError message=${outcome.message} $stats")
        }
        deliver(run, "result") {
            val fallback = onModelUnavailable
            synchronized(lock) {
                // A stop between the check in deliver() and here wins.
                if (activeRun !== run) return@deliver
                activeRun = null
            }
            when (outcome) {
                is Outcome.Text -> {
                    run.listener.onFinalResult(outcome.text)
                    run.listener.onListeningStopped()
                }
                is Outcome.Failure -> if (outcome.modelUnavailable && fallback != null) {
                    fallback(run.listener)
                } else {
                    run.listener.onError(outcome.message)
                    run.listener.onListeningStopped()
                }
            }
        }
    }

    private fun deliver(run: Run, kind: String, block: () -> Unit) {
        post {
            if (activeRun === run) {
                block()
            } else {
                VoxDebugLog.d(TAG, "drop late result kind=$kind session=${run.id}")
            }
        }
    }

    private inline fun cleanup(what: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            VoxDebugLog.e(TAG, "release $what failed: ${t.stackTraceToString()}")
        }
    }

    private class Stats {
        var prepareMs = 0L
        var samples = 0L
        var decodeNanos = 0L
        var finishMs = 0L
        var partials = 0

        override fun toString(): String {
            val audioMs = samples * 1000 / TINYASR_SAMPLE_RATE
            val decodeMs = decodeNanos / 1_000_000
            val rtf = if (samples == 0L) 0.0 else decodeNanos / 1e9 / (samples.toDouble() / TINYASR_SAMPLE_RATE)
            return "initMs=$prepareMs audioMs=$audioMs decodeMs=$decodeMs finishMs=$finishMs " +
                "rtf=${String.format(Locale.US, "%.3f", rtf)} partials=$partials"
        }
    }

    private fun nowMs(): Long = System.nanoTime() / 1_000_000

    companion object {
        const val ENGINE_ID = "tinyasr"
        private const val TAG = "TinyAsrStt"

        /** TinyASR default for its full-context pass. */
        private const val BEAM = 0

        /** Runs are serialized so two captures never overlap. */
        private val sharedWorker: Executor by lazy {
            Executors.newSingleThreadExecutor { r -> Thread(r, "vox-tinyasr").apply { isDaemon = true } }
        }

        private fun mainPoster(): (() -> Unit) -> Unit {
            val handler = Handler(Looper.getMainLooper())
            return { block -> handler.post(block) }
        }

        /** TinyASR recognizes exactly one language per session. */
        fun sessionLanguage(languageTag: String): String =
            if (languageTag.startsWith("en", ignoreCase = true)) "en" else "ru"
    }
}
