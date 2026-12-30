package ru.vox.assistant.ui.assistant

/**
 * Builds one spoken turn so a Plan notice cannot flush the answer.
 * The answer is spoken first and completes; the notice follows in the same utterance.
 */
object PlanNoticeSpeech {
    fun answerThenNotice(answer: String, notice: String?): String {
        val spoken = answer.trim()
        val extra = notice?.trim().orEmpty()
        return when {
            extra.isEmpty() -> spoken
            spoken.isEmpty() -> extra
            else -> "$spoken $extra"
        }
    }
}
