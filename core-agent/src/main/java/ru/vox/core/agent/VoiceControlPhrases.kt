package ru.vox.core.agent

/**
 * Lightweight phrase matcher for pause / last-step / resume while the agent is busy
 * or for fast-path control without waiting for a full ReAct turn.
 */
object VoiceControlPhrases {

    enum class Intent {
        PAUSE,
        LAST_ACTION,
        RESUME,
    }

    private val PAUSE = listOf(
        "пауза",
        "поставь на паузу",
        "поставить на паузу",
        "останови пока",
        "остановись пока",
        "стоп пока",
        "поставь паузу",
    )

    private val LAST = listOf(
        "что делалось последнее",
        "что делалось последним",
        "на чём остановились",
        "на чем остановились",
        "какой был последний шаг",
        "последний шаг",
        "что было последнее",
    )

    private val RESUME = listOf(
        "продолжи",
        "продолжай",
        "продолжай задачу",
        "продолжи задачу",
        "продолжить",
        "продолжить задачу",
    )

    fun match(utterance: String): Intent? {
        val normalized = utterance.trim().lowercase()
            .replace(Regex("""[?!.,…]"""), "")
            .replace(Regex("""\s+"""), " ")
        if (normalized.isBlank()) return null
        if (PAUSE.any { normalized == it || normalized.startsWith("$it ") }) return Intent.PAUSE
        if (LAST.any { normalized == it || normalized.startsWith("$it ") }) return Intent.LAST_ACTION
        if (RESUME.any { normalized == it || normalized.startsWith("$it ") }) return Intent.RESUME
        return null
    }
}
