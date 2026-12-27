package ru.vox.assistant.data.selfcheck

/**
 * Pure policy for Self-Check TTS probing — prefer live session TTS over a
 * competing cold [android.speech.tts.TextToSpeech] instance.
 */
object SelfCheckTtsPolicy {
    const val COLD_INIT_TIMEOUT_MS = 5_000L

    enum class ProbePath {
        SESSION,
        COLD,
    }

    data class Decision(
        val path: ProbePath,
        val ttsOk: Boolean,
        val ttsNote: String,
    )

    /**
     * @param sessionReady whether the live AgentSession TTS finished init successfully
     */
    fun decide(sessionReady: Boolean): Decision = if (sessionReady) {
        Decision(
            path = ProbePath.SESSION,
            ttsOk = true,
            ttsNote = "source=session init=ok",
        )
    } else {
        Decision(
            path = ProbePath.COLD,
            ttsOk = false, // filled after cold probe
            ttsNote = "source=cold",
        )
    }

    fun coldResult(initOk: Boolean, timedOut: Boolean): Decision {
        val note = when {
            timedOut -> "source=cold init=timeout"
            initOk -> "source=cold init=ok"
            else -> "source=cold init=fail"
        }
        return Decision(
            path = ProbePath.COLD,
            ttsOk = initOk && !timedOut,
            ttsNote = note,
        )
    }
}
