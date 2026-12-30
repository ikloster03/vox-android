package ru.vox.core.agent

/** Only complete, explicitly supported replies can approve a pending action. */
object VoiceConfirmationMatcher {

    enum class Result {
        CONFIRM,
        CANCEL,
        UNKNOWN,
    }

    val CONFIRM_PHRASES: Set<String> = setOf(
        "подтверждаю",
        "да",
        "да конечно",
        "да подтверждаю",
        "yes please",
        "ок",
        "хорошо",
        "выполни",
        "разрешаю",
        "согласен",
        "согласна",
        "делай",
        "подтвердить",
        "yes",
        "ok",
        "okay",
        "confirm",
    )

    val CANCEL_PHRASES: Set<String> = setOf(
        "отмена",
        "нет",
        "не надо",
        "стоп",
        "отбой",
        "отменить",
        "cancel",
        "no",
        "stop",
        "abort",
        "never mind",
        "не удаляй",
        "не подтверждай",
        "передумал",
        "передумала",
        "do not",
        "don't",
        "dont",
    )

    private val refusals = CANCEL_PHRASES + CONFIRM_PHRASES.map { "не $it" }

    fun match(utterance: String): Result {
        val normalized = normalize(utterance)
        if (normalized.isEmpty()) return Result.UNKNOWN
        // Match whole phrases, including multi-word vetoes in polite replies.
        val padded = " $normalized "
        if (refusals.any { " $it " in padded }) {
            // A self-correction such as «да нет» never authorizes the action.
            return if (normalized.substringBefore(' ') in CONFIRM_PHRASES) {
                Result.UNKNOWN
            } else {
                Result.CANCEL
            }
        }
        return if (normalized in CONFIRM_PHRASES) Result.CONFIRM else Result.UNKNOWN
    }

    fun normalize(utterance: String): String =
        utterance.trim().lowercase(java.util.Locale.ROOT)
            .replace('ё', 'е')
            .replace('’', '\'')
            .replace(Regex("""[.!?…,]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
}
