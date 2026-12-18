package ru.vox.assistant.ui.assistant

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import ru.vox.assistant.data.ChatMemoryStore
import ru.vox.core.agent.AgentOrchestrator
import ru.vox.core.agent.VoiceConfirmationMatcher
import ru.vox.core.debug.VoxDebugLog

/**
 * Application-scoped agent runner. Owns the ReAct coroutine so overlay [onStop]
 * after [open_app] cannot cancel multi-step automation. UI observes [state].
 */
class AgentSessionController(
    private val appScope: CoroutineScope,
    private val appContext: Context,
    private val host: AssistRuntime.Host,
) {
    data class State(
        val busy: Boolean = false,
        val userPhrase: String = "",
        val responseText: String = "",
        val statusLine: String = "",
        val awaitingConfirmation: Boolean = false,
        val confirmationSummary: String? = null,
        val speakSeq: Long = 0L,
        val speakText: String = "",
        val speakUtteranceId: String = UTTERANCE_ASSIST,
        val completedSeq: Long = 0L,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val seq = AtomicLong(0L)
    private var agentJob: Job? = null
    private var orchestrator: AgentOrchestrator? = null
    private var tts: TextToSpeech? = null
    @Volatile
    private var ttsReady = false

    private fun orchestrator(): AgentOrchestrator {
        return orchestrator ?: host.createOrchestrator(appContext).also { orchestrator = it }
    }

    fun ensureTts() {
        if (tts != null) return
        tts = TextToSpeech(appContext.applicationContext) { code ->
            if (code == TextToSpeech.SUCCESS) {
                tts?.language = Locale("ru", "RU")
                ttsReady = true
            } else {
                VoxDebugLog.e(TAG, "TTS init failed code=$code")
            }
        }
    }

    fun submit(userText: String) {
        val trimmed = userText.trim()
        if (trimmed.isEmpty()) return
        if (_state.value.busy) {
            VoxDebugLog.w(TAG, "submit ignored — agent busy")
            return
        }
        ensureTts()
        agentJob = appScope.launch {
            runTurn(trimmed)
        }
    }

    /** Cancel only on explicit user dismiss / new conflicting session — not on overlay onStop. */
    fun cancelActive() {
        agentJob?.cancel()
        agentJob = null
        _state.value = _state.value.copy(busy = false)
    }

    fun stopSpeaking() {
        runCatching { tts?.stop() }
    }

    fun destroy() {
        cancelActive()
        runCatching { tts?.shutdown() }
        tts = null
        ttsReady = false
    }

    private suspend fun runTurn(text: String) {
        val isConfirmToken =
            VoiceConfirmationMatcher.match(text) != VoiceConfirmationMatcher.Result.UNKNOWN
        _state.value = _state.value.copy(
            busy = true,
            userPhrase = text,
            responseText = "",
            statusLine = "Выполняю…",
            awaitingConfirmation = false,
            confirmationSummary = null,
        )
        try {
            val history = host.seedHistory()
            if (!isConfirmToken) {
                host.recordTurn(role = ChatMemoryStore.ROLE_USER, text = text)
            }
            val result = orchestrator().handleUserText(
                text,
                screenJson = host.currentScreenJson(),
                history = history,
            )
            if (result.awaitingConfirmation) {
                // Prefer the orchestrator's human-readable summary / prompt (no JSON / tool names).
                val summary = result.confirmationSummary
                    ?.takeIf { it.isNotBlank() }
                    ?: result.assistantText.orEmpty()
                val prompt = result.assistantText
                    ?.takeIf { it.isNotBlank() }
                    ?: buildString {
                        append("Подтвердите действие: ")
                        append(summary.ifBlank { "чувствительная операция" })
                        append(". Скажите «подтверждаю» или «отмена».")
                    }
                emitSpeak(prompt, UTTERANCE_CONFIRM)
                _state.value = _state.value.copy(
                    busy = false,
                    awaitingConfirmation = true,
                    confirmationSummary = summary,
                    responseText = summary,
                    statusLine = "Нужно подтверждение",
                    completedSeq = seq.incrementAndGet(),
                )
            } else {
                val reply = ru.vox.core.agent.AssistantMetaTags.strip(
                    result.error
                        ?: result.assistantText
                        ?: "Готово.",
                )
                host.recordTurn(
                    role = ChatMemoryStore.ROLE_ASSISTANT,
                    text = reply,
                    toolSummary = result.toolSummary,
                    toolsUsed = result.toolsUsed,
                )
                emitSpeak(reply, UTTERANCE_ASSIST)
                _state.value = _state.value.copy(
                    busy = false,
                    awaitingConfirmation = false,
                    confirmationSummary = null,
                    responseText = reply,
                    statusLine = "Готово",
                    completedSeq = seq.incrementAndGet(),
                )
            }
        } catch (e: CancellationException) {
            _state.value = _state.value.copy(busy = false)
            throw e
        } catch (e: Exception) {
            VoxDebugLog.e(TAG, "agent turn failed: ${e.message}")
            val err = "Ошибка: ${e.message ?: e.javaClass.simpleName}"
            host.recordTurn(role = ChatMemoryStore.ROLE_ASSISTANT, text = err)
            emitSpeak(err, UTTERANCE_ASSIST)
            _state.value = _state.value.copy(
                busy = false,
                responseText = err,
                statusLine = "Ошибка",
                completedSeq = seq.incrementAndGet(),
            )
        }
    }

    private fun emitSpeak(text: String, utteranceId: String) {
        if (text.isBlank()) return
        val next = seq.incrementAndGet()
        _state.value = _state.value.copy(
            speakSeq = next,
            speakText = text,
            speakUtteranceId = utteranceId,
        )
        if (ttsReady) {
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), utteranceId)
        } else {
            // TTS may still be initializing; retry shortly on main via speakSeq observers / delayed.
            appScope.launch {
                kotlinx.coroutines.delay(400)
                if (ttsReady && _state.value.speakSeq == next) {
                    tts?.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), utteranceId)
                }
            }
        }
    }

    companion object {
        private const val TAG = "AgentSession"
        const val UTTERANCE_ASSIST = "vox-assist"
        const val UTTERANCE_CONFIRM = "vox-confirm"
    }
}
