package ru.vox.core.agent

/**
 * Resumable ReAct step-budget continuation after hitting the per-turn limit.
 */
data class StepBudgetContinuation(
    val originalInstruction: String,
    val progressSummary: String,
    val stepsUsed: Int,
    val exhaustedBudget: Int,
)

object StepBudgetPolicy {
    const val DEFAULT_CHUNK = 100

    fun askToContinue(
        locale: AgentLocale,
        exhaustedBudget: Int,
        chunk: Int = DEFAULT_CHUNK,
    ): String = when (locale) {
        AgentLocale.RU ->
            "Выполнено $exhaustedBudget шагов, но цель ещё не достигнута. " +
                "Продолжить ещё на $chunk шагов?"
        AgentLocale.EN ->
            "Reached $exhaustedBudget steps without finishing the goal. " +
                "Continue for another $chunk steps?"
    }

    fun isContinueAffirmation(text: String): Boolean {
        val t = text.trim().lowercase()
        if (t.isEmpty()) return false
        val positives = listOf(
            "да", "ага", "угу", "хорошо", "ок", "окей", "ладно",
            "продолжай", "продолжи", "продолжить", "ещё", "еще",
            "ещё 100", "еще 100", "давай", "давай ещё", "давай еще",
            "yes", "y", "ok", "okay", "continue", "go on", "keep going",
            "another 100", "+100", "yes continue",
        )
        if (positives.any { t == it || t.startsWith("$it ") || t.endsWith(" $it") }) {
            return true
        }
        // Short RU/EN affirmations that include continue intent.
        if (Regex("""(?i)^(да|yes)[,!.\s]+(продолж|continue)""").containsMatchIn(t)) return true
        if (Regex("""(?i)продолж\w*\s*(ещ[её]\s*)?100""").containsMatchIn(t)) return true
        if (Regex("""(?i)\bcontinue\b.*\b100\b|\b100\b.*\bcontinue\b""").containsMatchIn(t)) return true
        return false
    }

    fun isDecline(text: String): Boolean {
        val t = text.trim().lowercase()
        val negatives = listOf(
            "нет", "не надо", "не нужно", "отмена", "стоп", "хватит", "отменить",
            "no", "nope", "cancel", "stop", "don't", "do not",
        )
        return negatives.any { t == it || t.startsWith("$it ") }
    }
}
