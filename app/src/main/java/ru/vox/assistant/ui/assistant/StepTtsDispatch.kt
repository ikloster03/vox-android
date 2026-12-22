package ru.vox.assistant.ui.assistant

/**
 * Pure helpers for step-narration TTS dispatch (no Android TTS dependency).
 * Keeps step speech from restarting STT and from being silently dropped
 * while the engine is still initializing.
 */
object StepTtsDispatch {
    const val UTTERANCE_STEP = AgentSessionController.UTTERANCE_STEP
    const val RETRY_DELAY_MS = 400L

    fun sanitizeStepPhrase(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        return runCatching {
            ru.vox.core.agent.UserFacingSpeechSanitizer.forSpeech(trimmed)
        }.getOrElse {
            // Never let sanitizer failure kill step narration.
            ru.vox.core.agent.ActionStepSpeechFormatter.forSpeech(trimmed)
        }.trim()
    }

    /** Step utterances must never complete the "final reply" auto-listen contract. */
    fun shouldIgnoreUtteranceForAutoListen(utteranceId: String?): Boolean =
        utteranceId == UTTERANCE_STEP

    /**
     * Whether to speak immediately, schedule a short retry, or skip.
     */
    enum class Action {
        SPEAK_NOW,
        RETRY_WHEN_READY,
        SKIP_BLANK,
    }

    fun decide(ttsReady: Boolean, sanitizedPhrase: String): Action = when {
        sanitizedPhrase.isBlank() -> Action.SKIP_BLANK
        ttsReady -> Action.SPEAK_NOW
        else -> Action.RETRY_WHEN_READY
    }
}
