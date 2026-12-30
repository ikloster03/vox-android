package ru.vox.assistant.ui.assistant

import ru.vox.core.agent.VoiceConfirmationMatcher

/**
 * Pure policy for STT after TTS (confirmation-only auto-listen) and quiet NO_MATCH handling.
 * Kept Android-UI-free for unit tests.
 *
 * Final task replies never auto-start the mic — ambient speech must not become a new task.
 * Confirmation prompts may auto-listen once while [awaitingConfirmation] is true.
 */
object PostTtsAutoListenPolicy {

    /** Short pause after TTS [onDone] so the mic does not catch the assistant's own voice. */
    const val POST_TTS_PAUSE_MS = 300L

    /** Pause after barge-in [tts.stop] before starting a fresh STT session. */
    const val POST_BARGE_IN_PAUSE_MS = 120L

    const val TTS_DONE_FALLBACK_MIN_MS = 15_000L
    const val TTS_DONE_FALLBACK_PER_CHAR_MS = 140L
    const val TTS_DONE_FALLBACK_MAX_MS = 90_000L
    const val TTS_DONE_FALLBACK_SPEAKING_POLL_MS = 1_000L

    /** Phrases that dismiss the overlay after an auto-listen reply (not confirmation mode). */
    val DISMISS_PHRASES: Set<String> = setOf(
        "нет",
        "отмена",
        "хватит",
        "закрой",
        "закрыть",
        "стоп",
        "отбой",
        "не надо",
        "всё",
        "все",
        "cancel",
        "stop",
        "close",
    )

    /**
     * Estimated upper bound for TTS duration: `max(15s, len * 140ms)` capped at [TTS_DONE_FALLBACK_MAX_MS].
     */
    fun fallbackTimeoutMs(textLength: Int): Long {
        val estimated = textLength.coerceAtLeast(0) * TTS_DONE_FALLBACK_PER_CHAR_MS
        return estimated.coerceAtLeast(TTS_DONE_FALLBACK_MIN_MS).coerceAtMost(TTS_DONE_FALLBACK_MAX_MS)
    }

    /**
     * Auto-listen only for an active confirmation prompt: voice mode, agent idle,
     * [awaitingConfirmation], matching [speakDoneSeq], and not barge-in interrupted.
     * Final replies (`awaitingConfirmation=false`) never auto-start STT.
     */
    fun shouldAutoListen(
        textMode: Boolean,
        busy: Boolean,
        speakDoneSeq: Long,
        expectedSpeakSeq: Long,
        interruptedSpeakSeq: Long = 0L,
        awaitingConfirmation: Boolean = false,
        awaitingClarification: Boolean = false,
    ): Boolean =
        (awaitingConfirmation || awaitingClarification) &&
            !textMode &&
            !busy &&
            expectedSpeakSeq > 0L &&
            speakDoneSeq > 0L &&
            speakDoneSeq == expectedSpeakSeq &&
            interruptedSpeakSeq < expectedSpeakSeq

    /** Quietly return to «Готово» — do not show STT error body or re-loop. */
    fun isBenignNoSpeechError(message: String): Boolean {
        val m = message.lowercase()
        return m.contains("error_no_match") ||
            m.contains("error_speech_timeout") ||
            m.contains("речь не обнаружена") ||
            m.contains("речь не распознана")
    }

    fun isDismissPhrase(utterance: String): Boolean {
        val normalized = VoiceConfirmationMatcher.normalize(utterance)
        if (normalized.isEmpty()) return false
        if (normalized in DISMISS_PHRASES) return true
        return DISMISS_PHRASES.any { phrase ->
            normalized == phrase ||
                normalized.startsWith("$phrase ") ||
                normalized.endsWith(" $phrase") ||
                normalized.contains(" $phrase ")
        }
    }
}
