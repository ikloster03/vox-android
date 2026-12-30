package ru.vox.core.agent

/**
 * In-session pending clarification. Ids stay here — never in chat history or UI.
 */
data class ClarificationChoiceOption(
    val id: String,
    val title: String,
    val details: String = "",
    /** Spoken status label (e.g. «на паузе») for free-text matching. */
    val statusLabel: String = "",
)

data class PendingClarification(
    val originalUserText: String,
    val question: String,
    val toolName: String? = null,
    val toolArguments: String? = null,
    val toolCallId: String? = null,
    /** Ordered candidates for Plan (and similar) choices. Empty for Telegram slots. */
    val choices: List<ClarificationChoiceOption> = emptyList(),
    val shownCount: Int = choices.size,
) {
    val choiceIds: List<String> get() = choices.map { it.id }
}

sealed class ClarificationOfferMatch {
    data class Unique(val id: String) : ClarificationOfferMatch()
    data object Ambiguous : ClarificationOfferMatch()
    data object None : ClarificationOfferMatch()
}

object ClarificationChoiceMatcher {
    private val ordinals: List<Pair<Regex, Int>> = listOf(
        Regex("""^(1|один|одна|перв(ую|ая|ый|ое)|first|one)$""") to 1,
        Regex("""^(2|два|две|втор(ую|ая|ой|ое)|second|two)$""") to 2,
        Regex("""^(3|три|трет(ью|ья|ий|ье)|third|three)$""") to 3,
        Regex("""^(4|четыре|четв[её]рт(ую|ая|ый|ое)|fourth|four)$""") to 4,
        Regex("""^(5|пять|пят(ую|ая|ый|ое)|fifth|five)$""") to 5,
    )

    fun parseIndex(utterance: String, shownCount: Int): Int? {
        if (shownCount <= 0) return null
        val n = VoiceConfirmationMatcher.normalize(utterance)
            .replace(Regex("""\b(задач[уаеи]|вариант|номер|option|task)\b"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (n.isEmpty()) return null
        n.toIntOrNull()?.let { value ->
            return value.takeIf { it in 1..shownCount }
        }
        for ((pattern, index) in ordinals) {
            if (pattern.matches(n) && index in 1..shownCount) return index
        }
        return null
    }

    /**
     * Match a free-text reply against offered titles/details before treating it
     * as a new unrelated request. Plan titles are often commands («позвони…»).
     */
    fun matchOffered(
        utterance: String,
        options: List<ClarificationChoiceOption>,
    ): ClarificationOfferMatch {
        if (options.isEmpty()) return ClarificationOfferMatch.None
        val n = VoiceConfirmationMatcher.normalize(utterance)
        if (n.isEmpty()) return ClarificationOfferMatch.None
        val hits = options.filter { option ->
            val title = VoiceConfirmationMatcher.normalize(option.title)
            val details = VoiceConfirmationMatcher.normalize(option.details)
            val status = VoiceConfirmationMatcher.normalize(option.statusLabel)
            (title.isNotEmpty() && (n == title || n.contains(title) || title.contains(n))) ||
                (details.isNotEmpty() && (n == details || n.contains(details) || details.contains(n))) ||
                (status.isNotEmpty() && (n == status || n.contains(status) || status.contains(n)))
        }.distinctBy { it.id }
        return when (hits.size) {
            0 -> ClarificationOfferMatch.None
            1 -> ClarificationOfferMatch.Unique(hits[0].id)
            else -> ClarificationOfferMatch.Ambiguous
        }
    }

    /**
     * Clarification cancel: whole-phrase refusal only.
     * Does not change [VoiceConfirmationMatcher] used for yes/no confirmations.
     */
    fun isWholePhraseCancel(utterance: String): Boolean {
        val n = VoiceConfirmationMatcher.normalize(utterance)
        if (n.isEmpty()) return false
        if (n in VoiceConfirmationMatcher.CANCEL_PHRASES) return true
        return VoiceConfirmationMatcher.CONFIRM_PHRASES.any { n == "не $it" }
    }

    fun looksUnrelatedNewRequest(utterance: String): Boolean {
        val n = VoiceConfirmationMatcher.normalize(utterance)
        if (n.isEmpty()) return false
        if (CallActionHeuristics.looksLikeTimeRequest(utterance)) return true
        val markers = listOf(
            "погод", "weather", "открой", "open ", "позвони", "call ",
            "будильник", "alarm", "таймер", "timer", "который час",
        )
        return markers.any { n.contains(it) }
    }
}
