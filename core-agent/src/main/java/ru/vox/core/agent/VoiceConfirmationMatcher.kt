package ru.vox.core.agent

/**
 * Parses a spoken confirmation reply («подтверждаю» / «отмена» and synonyms).
 *
 * Vetoes are evaluated before anchored assent so phrases like «не подтверждаю»
 * and «нет, не делай» never authorize. Assent is exact-or-prefix only — never
 * a trailing/substring hit that would accept ordinary commands containing «да».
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
    )

    /** Explicit multi-word refusals (RU/EN) checked before assent. */
    private val VETO_PHRASES: Set<String> = setOf(
        "не делай",
        "не подтверждаю",
        "не подтверждай",
        "do not confirm",
        "dont confirm",
        "don't confirm",
    )

    fun match(utterance: String): Result {
        val normalized = normalize(utterance)
        if (normalized.isEmpty()) return Result.UNKNOWN

        // 1. Vetoes first — including negated assent tokens.
        if (matchesVeto(normalized)) return Result.CANCEL

        // 2. Anchored RU/EN assent only (exact or polite prefix).
        if (matchesAnchoredAssent(normalized)) {
            // Mixed assent+veto ("да нет") must never authorize.
            if (hasCancelToken(normalized)) return Result.UNKNOWN
            return Result.CONFIRM
        }
        return Result.UNKNOWN
    }

    fun normalize(utterance: String): String =
        utterance.trim().lowercase(java.util.Locale.getDefault())
            .replace('ё', 'е')
            .replace(Regex("""[.!?…,]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

    private fun matchesVeto(normalized: String): Boolean {
        if (matchesExactOrPrefix(normalized, VETO_PHRASES)) return true
        if (matchesExactOrPrefix(normalized, CANCEL_PHRASES)) return true
        if (matchesNegatedAssent(normalized)) return true
        if (matchesEnglishDoNotConfirm(normalized)) return true
        return false
    }

    private fun matchesNegatedAssent(normalized: String): Boolean =
        CONFIRM_PHRASES.any { phrase ->
            val negated = "не $phrase"
            normalized == negated ||
                normalized.startsWith("$negated ") ||
                normalized.endsWith(" $negated") ||
                normalized.contains(" $negated ")
        }

    private fun matchesEnglishDoNotConfirm(normalized: String): Boolean {
        val prefixes = listOf("do not ", "dont ", "don't ")
        return prefixes.any { prefix ->
            CONFIRM_PHRASES.any { phrase ->
                val veto = prefix + phrase
                normalized == veto || normalized.startsWith("$veto ")
            }
        }
    }

    /**
     * Assent is anchored: whole utterance equals a confirm phrase, or begins with
     * one followed by a space (e.g. «да, конечно» → «да конечно»).
     * Trailing/substring matches are intentionally excluded.
     */
    private fun matchesAnchoredAssent(normalized: String): Boolean =
        CONFIRM_PHRASES.any { phrase ->
            normalized == phrase || normalized.startsWith("$phrase ")
        }

    private fun hasCancelToken(normalized: String): Boolean {
        val tokens = normalized.split(' ').filter { it.isNotEmpty() }
        if (tokens.size <= 1) return false
        // Skip the leading assent token(s) covered by the matched prefix; any
        // later cancel word makes the reply mixed/unclear.
        return tokens.drop(1).any { token -> token in CANCEL_PHRASES }
    }

    private fun matchesExactOrPrefix(normalized: String, phrases: Set<String>): Boolean =
        phrases.any { phrase ->
            normalized == phrase || normalized.startsWith("$phrase ")
        }
}
