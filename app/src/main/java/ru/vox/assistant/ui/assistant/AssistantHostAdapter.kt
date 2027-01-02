package ru.vox.assistant.ui.assistant

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import ru.vox.assistant.R
import ru.vox.assistant.ui.assistant.AgentSessionController.State
import ru.vox.assistant.ui.assistant.OverlaySessionController.Snapshot

/** One attachment. Only this host owns the recognizer lease, never the running agent job. */
internal class AssistantHostAdapter(
    private val context: Context,
    private val owner: LifecycleOwner,
    private val host: OverlayHost,
    private val bargeIn: Boolean,
    private val dismiss: () -> Unit,
) : DefaultLifecycleObserver,
    OverlayVoiceSession.Ui {
    private val runtime = host.runtime
    private val presenter = runtime.presentation
    private val agent = runtime.agentSession
    private val engine = runtime.host?.createStt(context)
    private var token = -1L
    private var collector: Job? = null
    private var initial = !host.restoring
    private var active = false
    private var detached = false
    private var snapshot: Snapshot
        get() = presenter.state.value
        set(value) = presenter.render(token, value)
    private val voice = OverlayVoiceSession(owner.lifecycleScope, engine, canListen = {
        available() && !snapshot.textMode && hasPermission()
    })

    private fun available() = active && !runtime.resources.closed && presenter.active(token)

    fun attach() {
        val state = agent?.state?.value ?: State()
        token = presenter.attach(host.id, state.speakSeq, state.dismissOverlaySeq)
        owner.lifecycle.addObserver(this)
    }

    override fun onStart(owner: LifecycleOwner) {
        if (detached || !presenter.active(token) || runtime.resources.closed) return
        active = true
        val current = agent?.state?.value ?: State()
        val open = initial &&
            !current.busy &&
            !current.awaitingConfirmation &&
            !current.awaitingClarification
        initial = false
        if (open) {
            if (bargeIn) agent?.stopSpeaking()
            listen(delay = if (bargeIn) PostTtsAutoListenPolicy.POST_BARGE_IN_PAUSE_MS else 0)
        }
        collector = owner.lifecycleScope.launch { observe(open) }
    }

    private suspend fun observe(open: Boolean) {
        val session = agent ?: return
        var previous: State? = null
        session.state.collect { state ->
            if (!available()) return@collect
            if (presenter.consumeDismissal(token, state.dismissOverlaySeq)) {
                stop(false)
                dismiss()
                return@collect
            }
            if ((previous != null || !open) && state.hasChanged(previous)) render(state)
            previous = state
            if (state.confirmationFinished() &&
                presenter.consumeSpeech(token, state.speakDoneSeq)
            ) {
                voice.maybeAutoListenAfterTts(
                    { session.state.value },
                    snapshot.textMode,
                    this@AssistantHostAdapter,
                )
            }
        }
    }

    private fun State.confirmationFinished() =
        !busy && !scenarioTurn && awaitingConfirmation && speakDoneSeq == speakSeq

    private fun State.hasChanged(previous: State?): Boolean {
        if (previous == null || previous.completedSeq != completedSeq) return true
        return previous.busy != busy ||
            previous.awaitingConfirmation != awaitingConfirmation ||
            previous.awaitingClarification != awaitingClarification ||
            previous.confirmationSummary != confirmationSummary
    }

    private fun render(state: State) {
        val view = snapshot.copy(busy = state.busy, userPhrase = state.userPhrase)
        snapshot = when {
            state.busy -> {
                voice.onAgentBusy()
                view.copy(
                    phase = AssistUiPhase.Executing,
                    statusLine = state.statusLine.ifBlank {
                        context.getString(R.string.assist_executing)
                    },
                )
            }
            state.awaitingConfirmation -> {
                voice.setAwaitingConfirmation(!view.textMode)
                view.copy(
                    phase = AssistUiPhase.Confirmation,
                    confirmationSummary = state.confirmationSummary,
                    statusLine = context.getString(R.string.assist_confirm_title),
                )
            }
            state.awaitingClarification || state.responseText.isNotBlank() -> {
                voice.onConfirmationResolved()
                view.copy(
                    phase = AssistUiPhase.Response,
                    responseText = state.responseText,
                    statusLine = if (state.awaitingClarification) {
                        state.statusLine.ifBlank {
                            context.getString(R.string.status_need_clarification)
                        }
                    } else {
                        context.getString(R.string.status_ok)
                    },
                )
            }
            else -> view
        }
    }

    override fun onStop(owner: LifecycleOwner) = stop(false)

    fun stop(interrupt: Boolean) {
        active = false
        collector?.cancel()
        collector = null
        voice.stopListeningIfNeeded("host-stop")
        if (presenter.active(token)) {
            agent?.state?.value?.let { presenter.consumeSpeech(token, it.speakSeq) }
            if (interrupt) agent?.stopSpeaking()
        }
    }

    override fun onDestroy(owner: LifecycleOwner) = detach()

    fun detach() {
        if (detached) return
        detached = true
        stop(false)
        presenter.detach(token)
        owner.lifecycle.removeObserver(this)
        engine?.destroy()
    }

    fun dispatch(event: AssistantEvent) {
        if (!available()) return
        when (event) {
            AssistantEvent.Type -> {
                voice.onTypingStarted()
                agent?.stopSpeaking()
                snapshot = snapshot.copy(textMode = true)
            }
            is AssistantEvent.Edit -> snapshot = snapshot.copy(typedCommand = event.value)
            AssistantEvent.Voice -> {
                snapshot = snapshot.copy(textMode = false)
                listen()
            }
            AssistantEvent.ListenAgain -> {
                agent?.stopSpeaking()
                listen(PostTtsAutoListenPolicy.POST_BARGE_IN_PAUSE_MS)
            }
            is AssistantEvent.Permission -> if (event.granted) listen() else needPermission()
            is AssistantEvent.Answer -> {
                voice.setAwaitingConfirmation(false)
                voice.acceptAndStop(event.token)?.let(::onFinalAccepted)
            }
            AssistantEvent.Submit -> if (!snapshot.busy) {
                voice.acceptAndStop(snapshot.typedCommand)?.let {
                    snapshot = snapshot.copy(typedCommand = "")
                    onFinalAccepted(it)
                }
            }
        }
    }

    private fun hasPermission() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    private fun needPermission() {
        snapshot = snapshot.copy(
            phase = AssistUiPhase.NeedMicPermission,
            statusLine = context.getString(R.string.assist_mic_permission_title),
        )
    }

    private fun listen(delay: Long = 0L) {
        if (snapshot.busy || snapshot.textMode) return
        when {
            !hasPermission() -> needPermission()
            engine == null -> onSttError(context.getString(R.string.assist_stt_unavailable), false)
            else -> voice.startListening(
                forConfirmation = agent?.state?.value?.awaitingConfirmation == true,
                ui = this,
                preDelayMs = delay,
            )
        }
    }

    override fun onFinalAccepted(text: String) {
        if (!available() || snapshot.busy) return
        snapshot = snapshot.copy(
            userPhrase = text,
            busy = true,
            phase = AssistUiPhase.Executing,
            statusLine = context.getString(R.string.assist_executing),
        )
        agent?.submit(text)
    }

    override fun onPartial(text: String, forConfirmation: Boolean) {
        snapshot = snapshot.copy(
            partial = text,
            statusLine = text.ifBlank { listeningLabel(forConfirmation) },
        )
    }

    private fun listeningLabel(confirm: Boolean) = context.getString(
        if (confirm) R.string.assist_confirm_listen else R.string.assist_listening,
    )

    override fun onListeningStarted(forConfirmation: Boolean, fromAutoAfterTts: Boolean) {
        snapshot = if (forConfirmation) {
            snapshot.copy(
                phase = AssistUiPhase.Confirmation,
                statusLine = listeningLabel(true),
                partial = "",
            )
        } else {
            OverlaySessionController.resetToListening(listeningLabel(false))
        }
    }

    override fun onDismissFromAutoListen() {
        if (available()) dismiss()
    }

    override fun onSttError(message: String, keepConfirmation: Boolean) {
        snapshot = if (keepConfirmation) {
            snapshot.copy(statusLine = message)
        } else {
            snapshot.copy(
                phase = AssistUiPhase.Response,
                responseText = message,
                statusLine = context.getString(R.string.status_ok),
            )
        }
    }

    override fun onBenignNoMatch() = Unit
}
