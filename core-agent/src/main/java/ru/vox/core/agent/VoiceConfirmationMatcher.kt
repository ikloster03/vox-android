package ru.vox.core.agent

/**
 * Parses a spoken confirmation reply («подтверждаю» / «отмена» and synonyms).
 */
object VoiceConfirmationMatcher {

    enum class Result {
        CONFIRM,
        CANCEL,
        UNKNOWN,
    }

    val CONFIRM_PHRASES: Set<String> = setOf(
        "подтверждаю",
        "да",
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
        "не надо",
    )

    fun match(utterance: String): Result {
        val normalized = normalize(utterance)
        if (normalized.isEmpty()) return Result.UNKNOWN
        if (matchesAny(normalized, CONFIRM_PHRASES)) return Result.CONFIRM
        if (matchesAny(normalized, CANCEL_PHRASES)) return Result.CANCEL
        return Result.UNKNOWN
    }

    fun normalize(utterance: String): String =
        utterance.trim().lowercase(java.util.Locale.getDefault())
            .replace('ё', 'е')
            .replace(Regex("""[.!?…,]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

    private fun matchesAny(normalized: String, phrases: Set<String>): Boolean {
        if (normalized in phrases) return true
        return phrases.any { phrase ->
            normalized == phrase ||
                normalized.startsWith("$phrase ") ||
                normalized.endsWith(" $phrase") ||
                normalized.contains(" $phrase ")
        }
    }
}
