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

    fun startListening(
        forConfirmation: Boolean = false,
        fromAutoAfterTts: Boolean = false,
        ui: Ui,
        stillEligible: () -> Boolean = { true },
    ): Boolean {
        val engine = stt ?: return false
        if (!canListen()) return false
        listenJob?.cancel()
        listenJob = null
        listenGate.invalidate(reason = "before-restart")
        if (engine.isListening) {
            runCatching { engine.stopListening() }
        }
        engine.hardReset("listen-again")
        val listenToken = listenGate.begin(reason = if (forConfirmation) "confirm" else "listen")
        _flags.update {
            it.copy(
                awaitingVoiceConfirmation = forConfirmation,
                autoListenAfterTts = fromAutoAfterTts && forConfirmation,
            )
        }
        ui.onListeningStarted(forConfirmation, fromAutoAfterTts)
        listenJob = scope.launch {
            delayFn(AndroidSpeechRecognizerSttEngine.RESTART_DELAY_MS)
            if (!listenGate.shouldAccept(listenToken)) {
                VoxDebugLog.d(
                    "Overlay",
                    "STT: drop late result kind=start-aborted token=$listenToken",
                )
                return@launch
            }
            if (!canListen() || !stillEligible()) {
                stopListeningIfNeeded("listen-no-longer-allowed")
                return@launch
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
        return true
    }

    /**
     * Confirmation-only auto-listen after TTS. Arguments come from the live
     * [AgentSessionController.State], not hand-picked test values.
     *
     * @return true when a listen session was started.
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
        delayFn(PostTtsAutoListenPolicy.POST_TTS_PAUSE_MS)
        // The post-TTS delay runs outside listenJob. Stop, typing or a manual
        // restart invalidates this generation even without a recomposition.
        val current = state()
        if (listenGate.current() != generation || !eligible(current)) return false
        return startListening(
            forConfirmation = OverlayListenMode.forConfirmationListen(
                awaitingConfirmation = current.awaitingConfirmation,
                awaitingClarification = current.awaitingClarification,
            ),
            fromAutoAfterTts = true,
            ui = ui,
            stillEligible = { eligible(state()) },
        )
    }
}
