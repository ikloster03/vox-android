package ru.vox.core.audio.tinyasr

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.suspendCancellableCoroutine
import ru.vox.core.audio.AudioFocusController
import ru.vox.core.audio.SttEngine
import ru.vox.core.audio.SttListener
import ru.vox.core.debug.VoxDebugLog
import kotlin.coroutines.resume

/**
 * On-device STT via TinyASR (Telegram). Streaming partials + end-of-turn; AudioRecord 16 kHz mono.
 *
 * Mic invariant: capture runs only between [startListening] and stop/destroy/error;
 * AudioRecord + native session always released in `finally`; late callbacks for a stale
 * [sessionGeneration] are dropped.
 */
class TinyAsrSttEngine(
    context: Context,
    private val asrModelFile: File,
    private val vadModelFile: File,
    private val language: String = "ru",
    private val audioFocusController: AudioFocusController = AudioFocusController(context),
    private val eouThreshold: Double = 0.5,
) : SttEngine {

    override val id: String = ENGINE_ID

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val sessionGeneration = AtomicInteger(0)
    private val stopRequested = AtomicBoolean(false)

    @Volatile
    private var listening: Boolean = false

    @Volatile
    private var activeListener: SttListener? = null

    private var worker: ExecutorService? = null

    override val isListening: Boolean
        get() = listening

    override suspend fun startListening(listener: SttListener) {
        activeListener = listener
        listening = true
        stopRequested.set(false)
        val sessionId = sessionGeneration.incrementAndGet()
        val focusGranted = audioFocusController.requestExclusive()
        VoxDebugLog.i(TAG, "startListening session=$sessionId lang=$language audioFocus=$focusGranted")

        suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation {
                stopRequested.set(true)
                invalidateSession("cancel")
            }
            val exec = synchronized(this) {
                worker?.shutdownNow()
                Executors.newSingleThreadExecutor { r ->
                    Thread(r, "vox-tinyasr").also { it.isDaemon = true }
                }.also { worker = it }
            }
            exec.execute {
                recognize(sessionId, listener)
                if (cont.isActive) cont.resume(Unit)
            }
        }
    }

    override fun stopListening() {
        VoxDebugLog.i(TAG, "STT: stop reason=stopListening")
        stopRequested.set(true)
        invalidateSession("stop")
        listening = false
        activeListener?.onListeningStopped()
        activeListener = null
        audioFocusController.abandon()
    }

    override fun destroy() {
        VoxDebugLog.i(TAG, "STT: destroy")
        stopRequested.set(true)
        invalidateSession("destroy")
        listening = false
        activeListener = null
        audioFocusController.abandon()
        synchronized(this) {
            worker?.shutdownNow()
            worker = null
        }
    }

    override fun hardReset(reason: String) {
        VoxDebugLog.i(TAG, "hardReset reason=$reason")
        stopRequested.set(true)
        invalidateSession("hardReset:$reason")
        listening = false
        audioFocusController.abandon()
    }

    @SuppressLint("MissingPermission")
    private fun recognize(sessionId: Int, listener: SttListener) {
        var recorder: AudioRecord? = null
        var nativeSession = 0L
        var partialCount = 0
        val committed = StringBuilder()
        var partialText = ""
        val t0 = System.currentTimeMillis()
        try {
            if (!isSessionActive(sessionId)) return
            val models = TinyAsrModelHolder.obtain(
                TinyAsrModelHolder.Paths(asrModelFile, vadModelFile),
            )
            if (models == 0L) {
                deliverError(sessionId, listener, "TinyASR модель не загружена (${TinyAsrModelHolder.lastError()})")
                return
            }
            if (!isSessionActive(sessionId)) return
            nativeSession = TinyAsrNative.sessionNew(
                models = models,
                lang = language,
                beam = 4,
                lowCpu = 0,
            )
            val minBuf = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
            if (minBuf <= 0) {
                deliverError(sessionId, listener, "AudioRecord недоступен (minBuffer=$minBuf)")
                return
            }
            val bufferSize = maxOf(minBuf, SAMPLE_RATE * 2)
            recorder = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize,
            )
            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                deliverError(sessionId, listener, "Не удалось инициализировать микрофон")
                return
            }
            recorder.startRecording()
            if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                deliverError(sessionId, listener, "Не удалось начать запись с микрофона")
                return
            }
            if (!isSessionActive(sessionId)) return
            deliver { if (isSessionActive(sessionId)) listener.onListeningStarted() }

            val shorts = ShortArray(CHUNK_SAMPLES)
            val floats = FloatArray(CHUNK_SAMPLES)
            var eouSeen = false

            while (isSessionActive(sessionId) && !stopRequested.get() && !eouSeen) {
                val read = recorder.read(shorts, 0, shorts.size)
                if (!isSessionActive(sessionId) || stopRequested.get()) break
                if (read < 0) {
                    deliverError(sessionId, listener, "Ошибка чтения микрофона: $read")
                    return
                }
                if (read == 0) continue
                for (i in 0 until read) {
                    floats[i] = shorts[i] / 32768f
                }
                val pushPcm = if (read == floats.size) floats else floats.copyOf(read)
                val json = TinyAsrNative.sessionPush(nativeSession, pushPcm)
                val events = TinyAsrEventParser.parseEvents(json)
                for (event in events) {
                    when (event) {
                        is TinyAsrEventParser.Event.Commit -> {
                            appendWords(committed, event.words)
                            partialText = ""
                        }
                        is TinyAsrEventParser.Event.Replace -> {
                            committed.setLength(0)
                            appendWords(committed, event.words)
                            partialText = ""
                        }
                        is TinyAsrEventParser.Event.Partial -> {
                            partialText = TinyAsrEventParser.wordsToText(event.open + event.tail)
                            partialCount++
                            val display = (committed.toString() + partialText).trim()
                            VoxDebugLog.d(TAG, "partial len=${display.length} n=$partialCount")
                            deliver {
                                if (isSessionActive(sessionId)) listener.onPartialResult(display)
                            }
                        }
                        is TinyAsrEventParser.Event.EndOfUtterance -> {
                            if (event.p > eouThreshold) {
                                VoxDebugLog.i(TAG, "eou p=${"%.2f".format(event.p)} at=${event.at}")
                                eouSeen = true
                            }
                        }
                        is TinyAsrEventParser.Event.Unknown -> Unit
                    }
                }
            }

            if (!isSessionActive(sessionId)) return

            val finishJson = TinyAsrNative.sessionFinish(nativeSession)
            for (event in TinyAsrEventParser.parseEvents(finishJson)) {
                when (event) {
                    is TinyAsrEventParser.Event.Commit -> appendWords(committed, event.words)
                    is TinyAsrEventParser.Event.Replace -> {
                        committed.setLength(0)
                        appendWords(committed, event.words)
                    }
                    else -> Unit
                }
            }
            val finalText = committed.toString().trim()
            val elapsed = System.currentTimeMillis() - t0
            VoxDebugLog.i(
                TAG,
                "final len=${finalText.length} partials=$partialCount elapsedMs=$elapsed",
            )
            listening = false
            deliver {
                if (isSessionActive(sessionId)) {
                    listener.onFinalResult(finalText)
                    listener.onListeningStopped()
                }
            }
            if (activeListener === listener) activeListener = null
            audioFocusController.abandon()
        } catch (t: Throwable) {
            VoxDebugLog.e(TAG, "recognize failed: ${t.javaClass.simpleName}: ${t.message}")
            deliverError(sessionId, listener, t.message ?: t.javaClass.simpleName)
        } finally {
            runCatching { recorder?.stop() }
            runCatching { recorder?.release() }
            if (nativeSession != 0L) {
                TinyAsrNative.sessionFree(nativeSession)
            }
        }
    }

    private fun appendWords(target: StringBuilder, words: List<TinyAsrEventParser.Word>) {
        val piece = TinyAsrEventParser.wordsToText(words)
        if (piece.isEmpty()) return
        if (target.isNotEmpty() && !target.last().isWhitespace() && !piece.first().isWhitespace()) {
            // TinyASR words usually carry spacing via join flags; still guard.
            val firstJoin = words.firstOrNull()?.join == true
            if (!firstJoin) target.append(' ')
        }
        target.append(piece)
    }

    private fun deliverError(sessionId: Int, listener: SttListener, message: String) {
        listening = false
        VoxDebugLog.e(TAG, "error session=$sessionId msgLen=${message.length}")
        deliver {
            // After stop/destroy, generation bumps — drop late errors.
            if (sessionGeneration.get() == sessionId) {
                listener.onError(message)
                listener.onListeningStopped()
            }
        }
        if (activeListener === listener) activeListener = null
        audioFocusController.abandon()
    }

    private fun deliver(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    private fun isSessionActive(sessionId: Int): Boolean =
        sessionId == sessionGeneration.get() && !stopRequested.get()

    private fun invalidateSession(reason: String) {
        val next = sessionGeneration.incrementAndGet()
        VoxDebugLog.d(TAG, "invalidate session gen=$next reason=$reason")
    }

    companion object {
        const val ENGINE_ID = "tinyasr"
        const val TAG = "TinyAsrStt"
        const val SAMPLE_RATE = 16_000
        /** ~100 ms of 16 kHz mono. */
        const val CHUNK_SAMPLES = 1_600
        const val RESTART_DELAY_MS = 150L

        /**
         * Mic-free readiness probe for Self-Check: load + push silence + finish.
         * Returns init duration ms or throws.
         */
        fun probeSilentPcm(
            asrModelFile: File,
            vadModelFile: File,
            language: String = "ru",
        ): Long {
            val t0 = System.currentTimeMillis()
            var session = 0L
            try {
                if (!TinyAsrNative.isAvailable()) {
                    throw IllegalStateException(TinyAsrNative.loadErrorOrNull() ?: "native_unavailable")
                }
                val models = TinyAsrModelHolder.obtain(
                    TinyAsrModelHolder.Paths(asrModelFile, vadModelFile),
                )
                if (models == 0L) {
                    throw IllegalStateException(TinyAsrModelHolder.lastError() ?: "load_failed")
                }
                session = TinyAsrNative.sessionNew(models, language, beam = 1, lowCpu = 1)
                val silence = FloatArray(CHUNK_SAMPLES)
                // A few chunks so VAD / decoder paths exercise without mic.
                repeat(5) {
                    TinyAsrNative.sessionPush(session, silence)
                }
                TinyAsrNative.sessionFinish(session)
                return System.currentTimeMillis() - t0
            } finally {
                if (session != 0L) TinyAsrNative.sessionFree(session)
            }
        }
    }
}
