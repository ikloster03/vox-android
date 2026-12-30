package ru.vox.core.audio.tinyasr

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Parses the event arrays returned by `tinyasr_session_push` / `tinyasr_session_finish`. */
object TinyAsrEventParser {

    /** [join]: written without a space before it. */
    data class Word(val text: String, val join: Boolean = false)

    sealed interface Event {
        data class Commit(val words: List<Word>) : Event
        data class Replace(val words: List<Word>) : Event
        data class Partial(val words: List<Word>) : Event
        data class EndOfTurn(val probability: Double) : Event
        data class Unknown(val type: String) : Event
    }

    /** @throws TinyAsrException when [json] is missing or malformed. */
    fun parse(json: String?): List<Event> {
        if (json == null) throw TinyAsrException("decode_failed")
        if (json == "[]") return emptyList()
        return try {
            Json.parseToJsonElement(json).jsonArray.map { parseEvent(it.jsonObject) }
        } catch (e: IllegalArgumentException) {
            // The parser's message quotes the input, which is the user's transcript.
            throw TinyAsrException("bad_events", e.javaClass.simpleName)
        }
    }

    private fun parseEvent(obj: JsonObject): Event {
        val type = requireNotNull(obj["type"]).jsonPrimitive.content
        return when (type) {
            "commit" -> Event.Commit(words(obj, "words"))
            "replace" -> Event.Replace(words(obj, "words"))
            "partial" -> Event.Partial(words(obj, "open") + words(obj, "tail"))
            "eou" -> Event.EndOfTurn(requireNotNull(obj["p"]).jsonPrimitive.doubleOrNull ?: 0.0)
            else -> Event.Unknown(type)
        }
    }

    private fun words(obj: JsonObject, key: String): List<Word> =
        requireNotNull(obj[key]).jsonArray.map { element ->
            val word = element.jsonObject
            Word(
                text = requireNotNull(word["text"]).jsonPrimitive.content,
                join = word["join"]?.jsonPrimitive?.booleanOrNull == true,
            )
        }

    fun toText(words: List<Word>): String = buildString {
        for (word in words) {
            if (isNotEmpty() && !word.join) append(' ')
            append(word.text)
        }
    }.trim()
}
