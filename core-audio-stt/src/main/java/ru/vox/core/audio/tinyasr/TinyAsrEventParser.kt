package ru.vox.core.audio.tinyasr

/**
 * Parses TinyASR session JSON event arrays without pulling a JSON dependency into unit tests.
 *
 * Events (UTF-8):
 * - `{"type":"commit","words":[{"text":"…","join":true?}…]}`
 * - `{"type":"partial","open":[…],"tail":[…]}`
 * - `{"type":"eou","at":…,"p":0.93}`
 * - `{"type":"replace","words":[…]}`
 */
object TinyAsrEventParser {

    data class Word(val text: String, val join: Boolean = false)

    sealed class Event {
        data class Commit(val words: List<Word>) : Event()
        data class Replace(val words: List<Word>) : Event()
        data class Partial(val open: List<Word>, val tail: List<Word>) : Event()
        data class EndOfUtterance(val at: Double, val p: Double) : Event()
        data class Unknown(val type: String) : Event()
    }

    fun parseEvents(json: String?): List<Event> {
        if (json.isNullOrBlank()) return emptyList()
        val trimmed = json.trim()
        if (!trimmed.startsWith("[")) return emptyList()
        val objects = splitTopLevelObjects(trimmed)
        return objects.mapNotNull { parseObject(it) }
    }

    fun wordsToText(words: List<Word>): String {
        if (words.isEmpty()) return ""
        val out = StringBuilder()
        for (word in words) {
            if (out.isNotEmpty() && !out.last().isWhitespace() && !word.join) {
                out.append(' ')
            }
            out.append(word.text)
        }
        return out.toString()
    }

    private fun parseObject(raw: String): Event? {
        val type = stringField(raw, "type") ?: return null
        return when (type) {
            "commit" -> Event.Commit(parseWordsArray(raw, "words"))
            "replace" -> Event.Replace(parseWordsArray(raw, "words"))
            "partial" -> Event.Partial(
                open = parseWordsArray(raw, "open"),
                tail = parseWordsArray(raw, "tail"),
            )
            "eou" -> Event.EndOfUtterance(
                at = numberField(raw, "at") ?: 0.0,
                p = numberField(raw, "p") ?: 0.0,
            )
            else -> Event.Unknown(type)
        }
    }

    private fun parseWordsArray(obj: String, field: String): List<Word> {
        val arr = arrayField(obj, field) ?: return emptyList()
        return splitTopLevelObjects(arr).mapNotNull { wordObj ->
            val text = stringField(wordObj, "text") ?: return@mapNotNull null
            Word(text = text, join = booleanField(wordObj, "join") == true)
        }
    }

    private fun splitTopLevelObjects(arrayOrObj: String): List<String> {
        val s = arrayOrObj.trim()
        if (s.isEmpty()) return emptyList()
        val body = when {
            s.startsWith("[") && s.endsWith("]") -> s.substring(1, s.length - 1).trim()
            s.startsWith("{") -> return listOf(s)
            else -> s
        }
        if (body.isEmpty()) return emptyList()
        val out = ArrayList<String>()
        var depth = 0
        var inString = false
        var escape = false
        var start = -1
        for (i in body.indices) {
            val c = body[i]
            if (inString) {
                when {
                    escape -> escape = false
                    c == '\\' -> escape = true
                    c == '"' -> inString = false
                }
                continue
            }
            when (c) {
                '"' -> inString = true
                '{' -> {
                    if (depth == 0) start = i
                    depth++
                }
                '}' -> {
                    depth--
                    if (depth == 0 && start >= 0) {
                        out.add(body.substring(start, i + 1))
                        start = -1
                    }
                }
            }
        }
        return out
    }

    private fun stringField(obj: String, name: String): String? {
        val key = "\"$name\""
        val idx = obj.indexOf(key)
        if (idx < 0) return null
        var i = idx + key.length
        while (i < obj.length && (obj[i] == ' ' || obj[i] == ':' || obj[i] == '\n' || obj[i] == '\r' || obj[i] == '\t')) {
            i++
        }
        if (i >= obj.length || obj[i] != '"') return null
        i++
        val sb = StringBuilder()
        var escape = false
        while (i < obj.length) {
            val c = obj[i]
            if (escape) {
                sb.append(
                    when (c) {
                        'n' -> '\n'
                        't' -> '\t'
                        'r' -> '\r'
                        '"' -> '"'
                        '\\' -> '\\'
                        '/' -> '/'
                        else -> c
                    },
                )
                escape = false
            } else when (c) {
                '\\' -> escape = true
                '"' -> return sb.toString()
                else -> sb.append(c)
            }
            i++
        }
        return null
    }

    private fun numberField(obj: String, name: String): Double? {
        val key = "\"$name\""
        val idx = obj.indexOf(key)
        if (idx < 0) return null
        var i = idx + key.length
        while (i < obj.length && (obj[i] == ' ' || obj[i] == ':' || obj[i] == '\n' || obj[i] == '\r' || obj[i] == '\t')) {
            i++
        }
        val start = i
        while (i < obj.length && (obj[i].isDigit() || obj[i] == '-' || obj[i] == '+' || obj[i] == '.' || obj[i] == 'e' || obj[i] == 'E')) {
            i++
        }
        if (i == start) return null
        return obj.substring(start, i).toDoubleOrNull()
    }

    private fun booleanField(obj: String, name: String): Boolean? {
        val key = "\"$name\""
        val idx = obj.indexOf(key)
        if (idx < 0) return null
        var i = idx + key.length
        while (i < obj.length && (obj[i] == ' ' || obj[i] == ':' || obj[i] == '\n' || obj[i] == '\r' || obj[i] == '\t')) {
            i++
        }
        return when {
            obj.startsWith("true", i) -> true
            obj.startsWith("false", i) -> false
            else -> null
        }
    }

    private fun arrayField(obj: String, name: String): String? {
        val key = "\"$name\""
        val idx = obj.indexOf(key)
        if (idx < 0) return null
        var i = idx + key.length
        while (i < obj.length && (obj[i] == ' ' || obj[i] == ':' || obj[i] == '\n' || obj[i] == '\r' || obj[i] == '\t')) {
            i++
        }
        if (i >= obj.length || obj[i] != '[') return null
        var depth = 0
        var inString = false
        var escape = false
        val start = i
        while (i < obj.length) {
            val c = obj[i]
            if (inString) {
                when {
                    escape -> escape = false
                    c == '\\' -> escape = true
                    c == '"' -> inString = false
                }
            } else when (c) {
                '"' -> inString = true
                '[' -> depth++
                ']' -> {
                    depth--
                    if (depth == 0) return obj.substring(start, i + 1)
                }
            }
            i++
        }
        return null
    }
}
