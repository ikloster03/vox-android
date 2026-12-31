package ru.vox.core.audio.tinyasr

import ru.vox.core.audio.tinyasr.TinyAsrEventParser.Event
import ru.vox.core.audio.tinyasr.TinyAsrEventParser.Word

/**
 * Folds TinyASR events of one utterance into text and decides when it is over.
 *
 * TinyASR is a dictation engine and never ends a stream by itself. An `eou` event only announces
 * a candidate end, which more speech cancels. The end is final once TinyASR commits the sentence
 * (end-of-turn head, or the VAD silence limit) and no open words remain.
 */
internal class TinyAsrUtterance(
    private val limits: Limits = Limits(),
) {
    data class Limits(
        val noSpeechMs: Long = 8_000L,
        val stallMs: Long = 6_000L,
        val maxMs: Long = 30_000L,
    )

    enum class End { TURN, NO_SPEECH, STALL, MAX_LENGTH }

    private var committed: List<Word> = emptyList()
    private var open: List<Word> = emptyList()
    private var audioMs = 0L
    private var changedAtMs = 0L
    private var turnClosed = false

    var heardSpeech = false
        private set

    var lastEndOfTurnProbability: Double? = null
        private set

    val text: String
        get() = TinyAsrEventParser.toText(committed + open)

    /** Applies the events produced by [chunkMs] of audio; returns the end reason, if reached. */
    fun accept(events: List<Event>, chunkMs: Long): End? {
        val before = text
        audioMs += chunkMs
        var sawCommit = false
        for (event in events) {
            when (event) {
                is Event.Commit -> if (event.words.isNotEmpty()) {
                    committed = committed + event.words
                    // The following partial event, if any, describes what is still open.
                    open = emptyList()
                    sawCommit = true
                }
                is Event.Replace -> committed = event.words
                is Event.Partial -> open = event.words
                is Event.EndOfTurn -> lastEndOfTurnProbability = event.probability
                is Event.Unknown -> Unit
            }
        }
        if (sawCommit) turnClosed = open.isEmpty()
        val after = text
        if (after.isNotEmpty()) heardSpeech = true
        if (after != before) changedAtMs = audioMs

        return when {
            turnClosed -> End.TURN
            !heardSpeech && audioMs >= limits.noSpeechMs -> End.NO_SPEECH
            heardSpeech && audioMs - changedAtMs >= limits.stallMs -> End.STALL
            audioMs >= limits.maxMs -> End.MAX_LENGTH
            else -> null
        }
    }

    /** Applies the events of `tinyasr_session_finish` and returns the final transcript. */
    fun finish(events: List<Event>): String {
        val live = text
        accept(events, 0L)
        val final = TinyAsrEventParser.toText(committed).ifEmpty { live }
        return stripTrailingStop(final)
    }

    companion object {
        /**
         * TinyASR always closes a sentence with "." or "...". Android STT does not, and local
         * command matching compares whole phrases ("да"), so only that automatic ending goes.
         */
        fun stripTrailingStop(text: String): String =
            text.trim().trimEnd('.', '…', '!').trimEnd()
    }
}
