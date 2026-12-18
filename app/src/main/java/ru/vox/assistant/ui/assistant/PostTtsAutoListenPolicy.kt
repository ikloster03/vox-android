package ru.vox.assistant.ui.assistant

import ru.vox.core.agent.VoiceConfirmationMatcher

/**
 * Pure policy for auto-starting STT after TTS finishes (and for quiet NO_MATCH handling).
 * Kept Android-UI-free for unit tests.
 */
object PostTtsAutoListenPolicy {

    /** Short pause after TTS [onDone] so the mic does not catch the assistant's own voice. */
    const val POST_TTS_PAUSE_MS = 300L

    const val TTS_DONE_FALLBACK_MIN_MS = 2_500L
    const val TTS_DONE_FALLBACK_PER_CHAR_MS = 70L
    const val TTS_DONE_FALLBACK_MAX_MS = 12_000L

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

    fun fallbackTimeoutMs(textLength: Int): Long {
        val estimated = TTS_DONE_FALLBACK_MIN_MS + textLength.coerceAtLeast(0) * TTS_DONE_FALLBACK_PER_CHAR_MS
        return estimated.coerceAtMost(TTS_DONE_FALLBACK_MAX_MS)
    }

    /**
     * Auto-listen only when the overlay is in voice mode, the agent is idle,
     * and [speakDoneSeq] matches the utterance we just finished speaking.
     */
    fun shouldAutoListen(
        textMode: Boolean,
        busy: Boolean,
        speakDoneSeq: Long,
        expectedSpeakSeq: Long,
    ): Boolean =
        !textMode &&
            !busy &&
            expectedSpeakSeq > 0L &&
            speakDoneSeq > 0L &&
            speakDoneSeq == expectedSpeakSeq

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
