package ru.vox.assistant.ui.assistant

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import ru.vox.assistant.ui.assistant.OverlaySessionController.Snapshot

internal sealed interface AssistantEvent {
    data object Type : AssistantEvent
    data object Voice : AssistantEvent
    data object ListenAgain : AssistantEvent
    data object Submit : AssistantEvent
    data class Edit(val value: String) : AssistantEvent
    data class Answer(val token: String) : AssistantEvent
    data class Permission(val granted: Boolean) : AssistantEvent
}

/** Service-owned session. No references to an Activity, lifecycle, or recognizer. */
internal class AssistantPresentation {
    private val current = MutableStateFlow(Snapshot())
    val state = current.asStateFlow()
    private var invocation: Long? = null
    private var speech = 0L
    private var dismissal = 0L
    private var lease = 0L

    fun attach(id: Long, spoken: Long, dismissed: Long): Long {
        if (invocation != id) {
            invocation = id
            current.value = Snapshot()
            dismissal = dismissed
        }
        // Never start listening for a prompt from a previous attachment.
        speech = spoken
        return ++lease
    }

    fun active(token: Long) = token == lease

    fun detach(token: Long) {
        if (active(token)) lease++
    }

    fun render(token: Long, snapshot: Snapshot) {
        if (active(token)) current.value = snapshot
    }

    fun consumeSpeech(token: Long, sequence: Long): Boolean {
        if (!active(token) || sequence <= speech || state.value.textMode) return false
        speech = sequence
        return true
    }

    fun consumeDismissal(token: Long, sequence: Long): Boolean {
        if (!active(token) || sequence <= dismissal) return false
        dismissal = sequence
        return true
    }
}

/** Activity facade. Service overlays can attach to the same presentation without a store. */
internal class AssistantScreenViewModel : ViewModel() {
    private var adapter: AssistantHostAdapter? = null

    fun state(runtime: AssistRuntime) = runtime.presentation.state

    fun bind(host: AssistantHostAdapter) {
        adapter?.detach()
        adapter = host
        host.attach()
    }

    fun unbind(host: AssistantHostAdapter) {
        if (adapter === host) {
            adapter = null
            host.detach()
        }
    }

    fun dispatch(event: AssistantEvent) {
        adapter?.dispatch(event)
    }

    override fun onCleared() {
        adapter?.detach()
        adapter = null
    }
}
