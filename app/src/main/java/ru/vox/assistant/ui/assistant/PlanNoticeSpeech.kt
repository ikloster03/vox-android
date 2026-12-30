package ru.vox.assistant.ui.assistant

/**
 * Builds one spoken turn so a Plan notice cannot flush the answer.
 * A normal answer is spoken first; the notice follows.
 * A confirmation or clarification question stays last.
 */
object PlanNoticeSpeech {
    fun answerThenNotice(answer: String, notice: String?): String =
        join(answer, notice)

    fun noticeThenQuestion(notice: String?, question: String): String =
        join(notice.orEmpty(), question)

    private fun join(first: String, second: String?): String {
        val head = first.trim()
        val tail = second?.trim().orEmpty()
        return when {
            tail.isEmpty() -> head
            head.isEmpty() -> tail
            else -> "$head $tail"
        }
    }
}
