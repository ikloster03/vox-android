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
    private val delayFn: suspend (Long) -> Unit = { ms -> delay(ms) },
) {
    data class Flags(
        val awaitingVoiceConfirmation: Boolean = false,
        val autoListenAfterTts: Boolean = false,
        val lastHandledSpeakDoneSeq: Long = 0L,
    )

    val listenGate = SttListenGate()

    private val _flags = MutableStateFlow(Flags())
    val flags: StateFlow<Flags> = _flags.asStateFlow()

    val awaitingVoiceConfirmation: Boolean get() = _flags.value.awaitingVoiceConfirmation
    val autoListenAfterTts: Boolean get() = _flags.value.autoListenAfterTts
    val lastHandledSpeakDoneSeq: Long get() = _flags.value.lastHandledSpeakDoneSeq

    var currentListenToken: Int = 0
        private set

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
    ) {
        val engine = stt ?: return
        listenJob?.cancel()
        listenJob = null
        listenGate.invalidate(reason = "before-restart")
        if (engine.isListening) {
            runCatching { engine.stopListening() }
        }
        engine.hardReset("listen-again")
        val listenToken = listenGate.begin(reason = if (forConfirmation) "confirm" else "listen")
        currentListenToken = listenToken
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
                VoxDebugLog.d("Overlay", "STT: drop late result kind=start-aborted token=$listenToken")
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
                    val trimmed = text.trim()
                    val snap = _flags.value
                    if (!forConfirmation && !snap.awaitingVoiceConfirmation &&
                        snap.autoListenAfterTts && PostTtsAutoListenPolicy.isDismissPhrase(trimmed)
                    ) {
                        _flags.update { it.copy(autoListenAfterTts = false) }
                        ui.onDismissFromAutoListen()
                    } else {
                        _flags.update { it.copy(autoListenAfterTts = false) }
                        ui.onFinalAccepted(trimmed)
                    }
                }

                override fun onError(message: String) {
                    if (!listenGate.shouldAccept(listenToken)) {
                        VoxDebugLog.d("Overlay", "STT: drop late result kind=error")
                        return
                    }
                    val snap = _flags.value
                    if (forConfirmation || snap.awaitingVoiceConfirmation) {
                        ui.onSttError(message, keepConfirmation = true)
                        return
                    }
                    if (snap.autoListenAfterTts && PostTtsAutoListenPolicy.isBenignNoSpeechError(message)) {
                        _flags.update { it.copy(autoListenAfterTts = false) }
                        listenGate.invalidate(reason = "benign-no-match")
                        ui.onBenignNoMatch()
                        return
                    }
                    _flags.update { it.copy(autoListenAfterTts = false) }
                    listenGate.invalidate(reason = "stt-error")
                    ui.onSttError(message, keepConfirmation = false)
                }
            })
        }
    }

    /**
     * Confirmation-only auto-listen after TTS. Arguments come from the live
     * [AgentSessionController.State], not hand-picked test values.
     *
     * @return true when a listen session was started.
     */
    suspend fun maybeAutoListenAfterTts(
        state: AgentSessionController.State,
        textMode: Boolean,
        ui: Ui,
    ): Boolean {
        val doneSeq = state.speakDoneSeq
        if (doneSeq <= 0L || doneSeq == lastHandledSpeakDoneSeq) return false
        if (state.scenarioTurn) return false
        if (!PostTtsAutoListenPolicy.shouldAutoListen(
                textMode = textMode,
                busy = state.busy,
                speakDoneSeq = doneSeq,
                expectedSpeakSeq = state.speakSeq,
                interruptedSpeakSeq = state.interruptedSpeakSeq,
                awaitingConfirmation = state.awaitingConfirmation,
                awaitingClarification = state.awaitingClarification,
            )
        ) {
            return false
        }
        _flags.update { it.copy(lastHandledSpeakDoneSeq = doneSeq) }
        delayFn(PostTtsAutoListenPolicy.POST_TTS_PAUSE_MS)
        if (textMode || state.busy) return false
        if (!PostTtsAutoListenPolicy.shouldAutoListen(
                textMode = textMode,
                busy = state.busy,
                speakDoneSeq = state.speakDoneSeq,
                expectedSpeakSeq = state.speakSeq,
                interruptedSpeakSeq = state.interruptedSpeakSeq,
                awaitingConfirmation = state.awaitingConfirmation,
                awaitingClarification = state.awaitingClarification,
            )
        ) {
            return false
        }
        startListening(
            forConfirmation = OverlayListenMode.forConfirmationListen(
                awaitingConfirmation = state.awaitingConfirmation,
                awaitingClarification = state.awaitingClarification,
            ),
            fromAutoAfterTts = true,
            ui = ui,
        )
        return true
    }
}
