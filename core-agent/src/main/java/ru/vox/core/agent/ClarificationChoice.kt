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

    /** Explicit token split — no JVM `\b` (unreliable for Cyrillic). */
    fun tokenize(text: String): List<String> {
        if (text.isEmpty()) return emptyList()
        val out = ArrayList<String>()
        val buf = StringBuilder()
        fun flush() {
            if (buf.isNotEmpty()) {
                out += buf.toString()
                buf.clear()
            }
        }
        for (ch in text) {
            if (ch.isLetterOrDigit()) {
                buf.append(ch)
            } else {
                flush()
            }
        }
        flush()
        return out
    }

    private val fillerWords: Set<String> = setOf(
        "пожалуйста", "please", "задачу", "задача", "задачи", "задаче",
        "вариант", "варианту", "номер", "option", "task", "ту", "та", "туту",
        "которая", "которое", "который", "которые", "что", "это", "вот",
        "про", "из", "для", "the", "a", "an",
    )

    private val functionWords: Set<String> = setOf(
        "в", "на", "и", "а", "с", "к", "у", "о", "об", "по", "из", "от",
        "до", "за", "со", "во", "to", "of", "for", "with", "at", "in",
    )

    private val bareConfirmWords: Set<String> = setOf(
        "да", "ок", "хорошо", "yes", "ok", "okay", "ага", "угу",
    )

    private val negationTokens: Set<String> = setOf(
        "не", "нет", "кроме", "без", "not", "except", "without", "no",
    )

    /**
     * Explicit imperative ↔ infinitive (and close forms) map — not loose stems.
     * Used so «позвони маме» can resolve «Позвонить маме» while choices are pending.
     */
    private val verbFormGroups: List<Set<String>> = listOf(
        setOf("позвони", "позвонить", "позвоните", "call"),
        setOf("открой", "открыть", "откройте", "open"),
        setOf("напиши", "написать", "напишите", "write"),
        setOf("купи", "купить", "купите", "buy"),
        setOf("продай", "продать", "продайте", "sell"),
        setOf("поставь", "поставить", "поставьте"),
        setOf("удали", "удалить", "удалите", "delete"),
        setOf("переименуй", "переименовать", "переименуйте", "rename"),
        setOf("запусти", "запустить", "запустите", "start"),
        setOf("включи", "включить", "включите"),
        setOf("выключи", "выключить", "выключите"),
    )

    private val commandStartTokens: Set<String> =
        verbFormGroups.flatten().toSet() + setOf("set", "send")

    fun parseIndex(utterance: String, shownCount: Int): Int? {
        if (shownCount <= 0) return null
        val n = VoiceConfirmationMatcher.normalize(utterance)
        if (n.isEmpty()) return null
        val tokens = tokenize(n).filterNot { it in fillerWords }
        val compact = tokens.joinToString(" ").ifBlank { n }
        compact.toIntOrNull()?.let { value ->
            return value.takeIf { it in 1..shownCount }
        }
        if (tokens.size == 1) {
            val only = tokens[0]
            only.toIntOrNull()?.let { value ->
                return value.takeIf { it in 1..shownCount }
            }
            for ((pattern, index) in ordinals) {
                if (pattern.matches(only) && index in 1..shownCount) return index
            }
        }
        for ((pattern, index) in ordinals) {
            if (pattern.matches(compact) && index in 1..shownCount) return index
        }
        return null
    }

    /**
     * Match a free-text reply against offered titles/details/status.
     *
     * Order: exact full title → (bare yes / non-exact negation ask again) →
     * verb-form command title → whole-word phrase → full status label.
     */
    fun matchOffered(
        utterance: String,
        options: List<ClarificationChoiceOption>,
    ): ClarificationOfferMatch {
        if (options.isEmpty()) return ClarificationOfferMatch.None
        val n = VoiceConfirmationMatcher.normalize(utterance)
        if (n.isEmpty()) return ClarificationOfferMatch.None

        // 1. Exact full title BEFORE negation / bare confirm
        //    («Не забыть позвонить врачу» must match that title).
        val exactTitle = options.filter {
            VoiceConfirmationMatcher.normalize(it.title) == n
        }.distinctBy { it.id }
        when (exactTitle.size) {
            1 -> return ClarificationOfferMatch.Unique(exactTitle[0].id)
            in 2..Int.MAX_VALUE -> return ClarificationOfferMatch.Ambiguous
        }

        if (isBareConfirm(n)) return ClarificationOfferMatch.Ambiguous
        // Negated reply that is not an exact title: re-ask while choices pending.
        if (hasNegation(n)) return ClarificationOfferMatch.Ambiguous

        val contentTokens = contentTokens(n)
        if (contentTokens.isEmpty()) return ClarificationOfferMatch.Ambiguous

        // 1b. Command-led reply with the same verb family as an offered title.
        // «позвони маме» vs «Позвонить маме» / «Позвонить папе».
        when (val verbLed = matchVerbFormTitle(contentTokens, options)) {
            is ClarificationOfferMatch.Unique,
            ClarificationOfferMatch.Ambiguous,
            -> return verbLed
            ClarificationOfferMatch.None -> Unit
        }

        // Longer sentence that starts a different command with no verb-form overlap.
        if (startsUnrelatedCommand(contentTokens, options)) {
            return ClarificationOfferMatch.None
        }

        // 2. Whole-word phrase matches on title, then details.
        val titlePhraseHits = options.filter { option ->
            val titleTokens = contentTokens(VoiceConfirmationMatcher.normalize(option.title))
            titleTokens.isNotEmpty() && isContiguousPhrase(contentTokens, titleTokens)
        }.distinctBy { it.id }
        when (titlePhraseHits.size) {
            1 -> return ClarificationOfferMatch.Unique(titlePhraseHits[0].id)
            in 2..Int.MAX_VALUE -> return ClarificationOfferMatch.Ambiguous
        }

        val detailPhraseHits = options.filter { option ->
            val detailTokens = contentTokens(VoiceConfirmationMatcher.normalize(option.details))
            detailTokens.isNotEmpty() && isContiguousPhrase(contentTokens, detailTokens)
        }.distinctBy { it.id }
        when (detailPhraseHits.size) {
            1 -> return ClarificationOfferMatch.Unique(detailPhraseHits[0].id)
            in 2..Int.MAX_VALUE -> return ClarificationOfferMatch.Ambiguous
        }

        // 3. Full status label (exact normalized label or full token phrase).
        val statusHits = options.filter { option ->
            val status = VoiceConfirmationMatcher.normalize(option.statusLabel)
            if (status.isEmpty()) return@filter false
            if (n == status) return@filter true
            val statusTokens = contentTokens(status)
            statusTokens.isNotEmpty() && contentTokens == statusTokens
        }.distinctBy { it.id }
        return when (statusHits.size) {
            0 -> ClarificationOfferMatch.None
            1 -> ClarificationOfferMatch.Unique(statusHits[0].id)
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

    /** True when [a] and [b] are the same verb in different listed forms. */
    fun sameVerbForm(a: String, b: String): Boolean {
        if (a == b) return true
        return verbFormGroups.any { a in it && b in it }
    }

    private fun isBareConfirm(n: String): Boolean {
        val tokens = tokenize(n)
        return tokens.size == 1 && tokens[0] in bareConfirmWords
    }

    private fun hasNegation(n: String): Boolean =
        tokenize(n).any { it in negationTokens }

    private fun contentTokens(n: String): List<String> =
        tokenize(n).filterNot { it in fillerWords || it in functionWords || it in bareConfirmWords }

    /**
     * Command-led reply whose first token is a verb-form of an offered title's first word.
     * If the remaining content equals that title's rest → Unique; otherwise Ambiguous
     * (never fall through to a new request). No verb-form overlap → None.
     */
    private fun matchVerbFormTitle(
        contentTokens: List<String>,
        options: List<ClarificationChoiceOption>,
    ): ClarificationOfferMatch {
        if (contentTokens.isEmpty()) return ClarificationOfferMatch.None
        val verb = contentTokens.first()
        if (verb !in commandStartTokens) return ClarificationOfferMatch.None
        val rest = contentTokens.drop(1)
        val overlapping = options.filter { option ->
            val titleTokens = contentTokens(VoiceConfirmationMatcher.normalize(option.title))
            titleTokens.isNotEmpty() && sameVerbForm(verb, titleTokens.first())
        }
        if (overlapping.isEmpty()) return ClarificationOfferMatch.None
        val exactRest = overlapping.filter { option ->
            val titleTokens = contentTokens(VoiceConfirmationMatcher.normalize(option.title))
            titleTokens.drop(1) == rest
        }.distinctBy { it.id }
        return when (exactRest.size) {
            1 -> ClarificationOfferMatch.Unique(exactRest[0].id)
            else -> ClarificationOfferMatch.Ambiguous
        }
    }

    /**
     * Contiguous subsequence match (whole tokens only — never raw substring).
     * Also allows the utterance content tokens to equal the phrase.
     */
    private fun isContiguousPhrase(haystack: List<String>, needle: List<String>): Boolean {
        if (needle.isEmpty() || haystack.isEmpty()) return false
        if (haystack == needle) return true
        if (needle.size <= haystack.size) {
            outer@ for (i in 0..(haystack.size - needle.size)) {
                for (j in needle.indices) {
                    if (haystack[i + j] != needle[j]) continue@outer
                }
                return true
            }
        }
        if (haystack.size < needle.size) {
            outer2@ for (i in 0..(needle.size - haystack.size)) {
                for (j in haystack.indices) {
                    if (needle[i + j] != haystack[j]) continue@outer2
                }
                return true
            }
        }
        return false
    }

    /** Command-led with no verb-form overlap against offered titles → may become a new request. */
    private fun startsUnrelatedCommand(
        contentTokens: List<String>,
        options: List<ClarificationChoiceOption>,
    ): Boolean {
        if (contentTokens.isEmpty()) return false
        val first = contentTokens.first()
        if (first !in commandStartTokens) return false
        val overlapsVerb = options.any { option ->
            val titleTokens = contentTokens(VoiceConfirmationMatcher.normalize(option.title))
            titleTokens.isNotEmpty() && sameVerbForm(first, titleTokens.first())
        }
        return !overlapsVerb
    }
}
