package ru.vox.assistant.ui.assistant

import java.util.concurrent.atomic.AtomicInteger

/**
 * Generation token for UI-owned STT sessions.
 * After stop/dismiss/submit, bump the generation so late SpeechRecognizer
 * callbacks are ignored and never submitted to the agent.
 */
class SttListenGate {
    private val generation = AtomicInteger(0)

    fun current(): Int = generation.get()

    /** Invalidate the active listen session. Returns the new generation (inactive until [begin]). */
    fun invalidate(reason: String = "stop"): Int {
        val next = generation.incrementAndGet()
        lastInvalidateReason = reason
        return next
    }

    /**
     * Begin a new listen session. Returns the token that must be passed to
     * [shouldAccept] from STT callbacks.
     */
    fun begin(reason: String = "start"): Int {
        val next = generation.incrementAndGet()
        lastBeginReason = reason
        return next
    }

    fun shouldAccept(token: Int): Boolean =
        token > 0 && token == generation.get()

    /**
     * Both typed input and a final STT callback retire the active listener.
     * Preserve the complete phrase for the agent's single consent decision.
     */
    fun acceptInput(text: String, voiceToken: Int? = null): String? {
        val input = text.trim().ifEmpty { return null }
        if (voiceToken == null) {
            invalidate("typed-input")
        } else if (voiceToken <= 0 || !generation.compareAndSet(voiceToken, voiceToken + 1)) {
            return null
        }
        return input
    }

    /** Pure helper for unit tests without constructing a gate. */
    companion object {
        fun shouldAccept(activeGeneration: Int, callbackGeneration: Int): Boolean =
            callbackGeneration > 0 && callbackGeneration == activeGeneration
    }

    @Volatile
    var lastInvalidateReason: String = ""
        private set

    @Volatile
    var lastBeginReason: String = ""
        private set
}
