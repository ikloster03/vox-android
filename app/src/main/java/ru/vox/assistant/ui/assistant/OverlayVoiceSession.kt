package ru.vox.assistant.ui.assistant

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.vox.core.audio.AndroidSpeechRecognizerSttEngine
import ru.vox.core.audio.SttEngine
import ru.vox.core.audio.SttListener
import ru.vox.core.debug.VoxDebugLog

/**
 * Production overlay STT path: recognizer callback → [SttListenGate] →
 * accepted phrase submit. Sole owner of [awaitingVoiceConfirmation],
 * [autoListenAfterTts], and [lastHandledSpeakDoneSeq] so Compose and STT
 * callbacks never diverge. [AssistantOverlayScreen] reads [flags] and
 * mutates them only through explicit methods here.
 *
 * Every delayed mic start (initial barge-in, «Слушать снова», post-TTS
 * confirmation, recognizer restart) is owned by [listenJob]. Close / stop /
 * dispose / typing cancel that job so a delay cannot reopen the mic after
 * [stopListeningIfNeeded].
 *
 * [delayFn] is the only clock seam; production uses [delay].
 */
class OverlayVoiceSession(
    private val scope: CoroutineScope,
    private val stt: SttEngine?,
    private val canListen: () -> Boolean = { true },
    private val delayFn: suspend (Long) -> Unit = { ms -> delay(ms) },
) {
    data class Flags(
        val awaitingVoiceConfirmation: Boolean = false,
        val autoListenAfterTts: Boolean = false,
        val lastHandledSpeakDoneSeq: Long = 0L,
    )

    private val listenGate = SttListenGate()

    private val _flags = MutableStateFlow(Flags())
    val flags: StateFlow<Flags> = _flags.asStateFlow()

    val awaitingVoiceConfirmation: Boolean get() = _flags.value.awaitingVoiceConfirmation
    val autoListenAfterTts: Boolean get() = _flags.value.autoListenAfterTts
    val lastHandledSpeakDoneSeq: Long get() = _flags.value.lastHandledSpeakDoneSeq

    /** Session-owned job for delayed starts and the active recognizer wait. */
    private var listenJob: Job? = null

    interface Ui {
        fun onPartial(text: String, forConfirmation: Boolean)
        fun onListeningStarted(forConfirmation: Boolean, fromAutoAfterTts: Boolean)
        fun onFinalAccepted(text: String)
        fun onDismissFromAutoListen()
        fun onSttError(message: String, keepConfirmation: Boolean)
        fun onBenignNoMatch()
    }

    /** Agent entered a yes/no confirmation prompt (may be mid-listen). */
    fun setAwaitingConfirmation(value: Boolean) {
        _flags.update { it.copy(awaitingVoiceConfirmation = value) }
    }

    /**
     * User switched to typed input: stop STT and drop voice-confirm re-listen,
     * matching main's [stopVoiceInputForTyping] semantics.
     */
    fun onTypingStarted() {
        stopListeningIfNeeded(reason = "typing")
        _flags.update { it.copy(awaitingVoiceConfirmation = false) }
    }

    /** Agent is busy executing — never auto-listen mid-turn. */
    fun onAgentBusy() {
        _flags.update { it.copy(autoListenAfterTts = false) }
    }

    /** Clarification or final reply — confirmation listen mode ends. */
    fun onConfirmationResolved() {
        _flags.update { it.copy(awaitingVoiceConfirmation = false) }
    }

    /** Clear pending post-TTS auto-listen (e.g. barge-in on overlay open). */
    fun clearAutoListenAfterTts() {
        _flags.update { it.copy(autoListenAfterTts = false) }
    }

    fun stopListeningIfNeeded(reason: String = "stop") {
        listenJob?.cancel()
        listenJob = null
        listenGate.invalidate(reason)
        _flags.update { it.copy(autoListenAfterTts = false) }
        val engine = stt ?: return
        runCatching { engine.stopListening() }
            .onFailure { VoxDebugLog.e("Overlay", "STT stop failed: ${it.stackTraceToString()}") }
        VoxDebugLog.i("Overlay", "STT: stop reason=$reason")
    }

    /**
     * Gate + mic-off, then deliver the phrase. Returns the accepted text, or
     * null when the token is stale / the input is blank.
     */
    fun acceptAndStop(text: String, voiceToken: Int? = null): String? {
        val trimmed = listenGate.acceptInput(text, voiceToken) ?: return null
        _flags.update { it.copy(awaitingVoiceConfirmation = false) }
        stopListeningIfNeeded(reason = "phrase-accepted")
        return trimmed
    }

    /**
     * Arm a listen after an optional [preDelayMs] owned by [listenJob].
     * Returns true when the session was armed (STT may still abort during delays).
     */
    fun startListening(
        forConfirmation: Boolean = false,
        fromAutoAfterTts: Boolean = false,
        ui: Ui,
        stillEligible: () -> Boolean = { true },
        preDelayMs: Long = 0L,
    ): Boolean {
        val engine = stt ?: return false
        if (!canListen()) return false
        listenJob?.cancel()
        listenJob = null
        listenGate.invalidate(reason = "before-restart")
        val armedGeneration = listenGate.current()
        if (engine.isListening) {
            runCatching { engine.stopListening() }
        }
        engine.hardReset("listen-again")
        _flags.update {
            it.copy(
                awaitingVoiceConfirmation = forConfirmation,
                autoListenAfterTts = fromAutoAfterTts && forConfirmation,
            )
        }
        ui.onListeningStarted(forConfirmation, fromAutoAfterTts)
        listenJob = scope.launch {
            if (preDelayMs > 0L) {
                delayFn(preDelayMs)
                if (listenGate.current() != armedGeneration || !canListen() || !stillEligible()) {
                    VoxDebugLog.d(
                        "Overlay",
                        "STT: drop delayed start kind=pre-delay-aborted gen=$armedGeneration",
                    )
                    return@launch
                }
            }
            openRecognizer(
                engine = engine,
                forConfirmation = forConfirmation,
                ui = ui,
                stillEligible = stillEligible,
            )
        }
        return true
    }

    private suspend fun openRecognizer(
        engine: SttEngine,
        forConfirmation: Boolean,
        ui: Ui,
        stillEligible: () -> Boolean,
    ) {
        val listenToken = listenGate.begin(reason = if (forConfirmation) "confirm" else "listen")
        delayFn(AndroidSpeechRecognizerSttEngine.RESTART_DELAY_MS)
        if (!listenGate.shouldAccept(listenToken)) {
            VoxDebugLog.d(
                "Overlay",
                "STT: drop late result kind=start-aborted token=$listenToken",
            )
            return
        }
        if (!canListen() || !stillEligible()) {
            stopListeningIfNeeded("listen-no-longer-allowed")
            return
        }
        engine.startListening(object : SttListener {
            override fun onPartialResult(text: String) {
                if (!listenGate.shouldAccept(listenToken)) {
                    VoxDebugLog.d("Overlay", "STT: drop late result kind=partial")
                    return
                }
                ui.onPartial(text, forConfirmation)
            }

            override fun onFinalResult(text: String) {
                if (!listenGate.shouldAccept(listenToken)) {
                    VoxDebugLog.d("Overlay", "STT: drop late result kind=final")
                    return
                }
                ui.onPartial(text, forConfirmation)
                val snap = _flags.value
                val trimmed = acceptAndStop(text, listenToken) ?: return
                val confirming = forConfirmation || snap.awaitingVoiceConfirmation
                if (!confirming &&
                    snap.autoListenAfterTts &&
                    PostTtsAutoListenPolicy.isDismissPhrase(trimmed)
                ) {
                    ui.onDismissFromAutoListen()
                } else {
                    ui.onFinalAccepted(trimmed)
                }
            }

            override fun onError(message: String) {
                if (!listenGate.shouldAccept(listenToken)) {
                    VoxDebugLog.d("Overlay", "STT: drop late result kind=error")
                    return
                }
                val snap = _flags.value
                // Keep the prompt available, but never accept consent from a failed listener.
                stopListeningIfNeeded("stt-error")
                if (snap.autoListenAfterTts &&
                    PostTtsAutoListenPolicy.isBenignNoSpeechError(message)
                ) {
                    ui.onBenignNoMatch()
                } else {
                    ui.onSttError(
                        message,
                        keepConfirmation =
                        forConfirmation || snap.awaitingVoiceConfirmation,
                    )
                }
            }
        })
    }

    /**
     * Confirmation-only auto-listen after TTS. Arguments come from the live
     * [AgentSessionController.State], not hand-picked test values.
     *
     * The post-TTS pause is owned by [listenJob] so stop/typing cancel it.
     *
     * @return true when a listen session reached the recognizer start.
     */
    suspend fun maybeAutoListenAfterTts(
        state: () -> AgentSessionController.State,
        textMode: Boolean,
        ui: Ui,
    ): Boolean {
        val doneSeq = state().speakDoneSeq
        if (doneSeq <= lastHandledSpeakDoneSeq) return false

        fun eligible(current: AgentSessionController.State): Boolean = !current.scenarioTurn &&
            current.speakDoneSeq == doneSeq &&
            PostTtsAutoListenPolicy.shouldAutoListen(
                textMode = textMode,
                busy = current.busy,
                speakDoneSeq = doneSeq,
                expectedSpeakSeq = current.speakSeq,
                interruptedSpeakSeq = current.interruptedSpeakSeq,
                awaitingConfirmation = current.awaitingConfirmation,
                awaitingClarification = current.awaitingClarification,
            )

        if (!eligible(state())) return false
        val generation = listenGate.current()
        _flags.update { it.copy(lastHandledSpeakDoneSeq = doneSeq) }

        listenJob?.cancel()
        val pauseJob = scope.launch {
            delayFn(PostTtsAutoListenPolicy.POST_TTS_PAUSE_MS)
        }
        listenJob = pauseJob
        try {
            pauseJob.join()
        } finally {
            // The caller can be cancelled independently of the session scope.
            if (!pauseJob.isCompleted) pauseJob.cancel()
        }
        if (pauseJob.isCancelled) return false
        if (listenGate.current() != generation || !eligible(state())) return false

        val current = state()
        return startListening(
            forConfirmation = OverlayListenMode.forConfirmationListen(
                awaitingConfirmation = current.awaitingConfirmation,
                awaitingClarification = current.awaitingClarification,
            ),
            fromAutoAfterTts = true,
            ui = ui,
            stillEligible = { eligible(state()) },
        ).also {
            // With an immediate clock, startListening's job already ran; report
            // whether the recognizer was opened via stillEligible / gate checks.
            // Callers assert stt.startCount; returning true means arming succeeded.
        }
    }
}
