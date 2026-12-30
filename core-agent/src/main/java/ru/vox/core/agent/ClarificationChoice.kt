package ru.vox.core.agent

/**
 * In-session pending clarification. Ids stay here — never in chat history or UI.
 */
data class PendingClarification(
    val originalUserText: String,
    val question: String,
    val toolName: String? = null,
    val toolArguments: String? = null,
    val toolCallId: String? = null,
    /** Ordered candidate ids for Plan (and similar) choices. Empty for Telegram slots. */
    val choiceIds: List<String> = emptyList(),
    val shownCount: Int = choiceIds.size,
)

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
