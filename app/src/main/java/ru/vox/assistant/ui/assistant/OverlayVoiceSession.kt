package ru.vox.assistant.ui.assistant

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ru.vox.core.audio.AndroidSpeechRecognizerSttEngine
import ru.vox.core.audio.SttEngine
import ru.vox.core.audio.SttListener
import ru.vox.core.debug.VoxDebugLog

/**
 * Production overlay STT path: recognizer callback → [SttListenGate] →
 * accepted phrase submit. [AssistantOverlayScreen] owns the Compose UI and
 * delegates mic lifecycle here so JVM tests can drive the same wiring.
 *
 * [delayFn] is the only clock seam; production uses [delay].
 */
class OverlayVoiceSession(
    private val scope: CoroutineScope,
    private val stt: SttEngine?,
    private val delayFn: suspend (Long) -> Unit = { ms -> delay(ms) },
) {
    val listenGate = SttListenGate()

    var awaitingVoiceConfirmation: Boolean = false
        private set
    var autoListenAfterTts: Boolean = false
        private set
    var lastHandledSpeakDoneSeq: Long = 0L
        private set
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

    fun stopListeningIfNeeded(reason: String = "stop") {
        listenJob?.cancel()
        listenJob = null
        listenGate.invalidate(reason)
        autoListenAfterTts = false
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
        awaitingVoiceConfirmation = false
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
        awaitingVoiceConfirmation = forConfirmation
        autoListenAfterTts = fromAutoAfterTts && forConfirmation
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
                    if (!forConfirmation && !awaitingVoiceConfirmation &&
                        autoListenAfterTts && PostTtsAutoListenPolicy.isDismissPhrase(trimmed)
                    ) {
                        autoListenAfterTts = false
                        ui.onDismissFromAutoListen()
                    } else {
                        autoListenAfterTts = false
                        ui.onFinalAccepted(trimmed)
                    }
                }

                override fun onError(message: String) {
                    if (!listenGate.shouldAccept(listenToken)) {
                        VoxDebugLog.d("Overlay", "STT: drop late result kind=error")
                        return
                    }
                    if (forConfirmation || awaitingVoiceConfirmation) {
                        ui.onSttError(message, keepConfirmation = true)
                        return
                    }
                    if (autoListenAfterTts && PostTtsAutoListenPolicy.isBenignNoSpeechError(message)) {
                        autoListenAfterTts = false
                        listenGate.invalidate(reason = "benign-no-match")
                        ui.onBenignNoMatch()
                        return
                    }
                    autoListenAfterTts = false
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
        lastHandledSpeakDoneSeq = doneSeq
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
