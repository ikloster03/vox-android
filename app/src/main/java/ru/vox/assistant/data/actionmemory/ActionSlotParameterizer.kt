package ru.vox.assistant.data.actionmemory

import ru.vox.assistant.data.ActionRecipeSlot

/**
 * Detects reusable slots from UI action arguments that appear in the user request.
 */
object ActionSlotParameterizer {
    data class Detection(
        val slotName: String?,
        val literal: String?,
        val slots: List<ActionRecipeSlot>,
    )

    private val TIME_HH_MM = Regex("""(?<![:\d])([01]?\d|2[0-3]):([0-5]\d)(?![:\d])""")
    private val PURE_DIGITS = Regex("""^\d{1,6}$""")

    fun detect(
        action: String,
        argText: String?,
        userQuery: String,
        existingSlots: List<ActionRecipeSlot> = emptyList(),
    ): Detection {
        val raw = argText?.trim().orEmpty()
        if (raw.isEmpty()) {
            return Detection(slotName = null, literal = null, slots = existingSlots)
        }
        val query = userQuery.trim()
        if (query.isEmpty()) {
            return Detection(slotName = null, literal = raw, slots = existingSlots)
        }

        // Prefer full HH:MM from the query when arg is a numeric hour fragment ("16" ⊂ "16:30").
        val timeFromQuery = expandToTimeInQuery(raw, query)
        val value = timeFromQuery ?: raw
        if (timeFromQuery == null && !containsAsFragment(query, value)) {
            return Detection(slotName = null, literal = raw, slots = existingSlots)
        }

        val name = when {
            looksLikeTime(value) -> "time"
            looksLikeDuration(value) -> "duration"
            action.equals("set_text", ignoreCase = true) && looksLikeQuery(value, query) -> "query"
            action.equals("set_text", ignoreCase = true) -> "text"
            looksLikeRecipient(value) -> "recipient"
            else -> "text"
        }
        val slot = ActionRecipeSlot(name = name, required = true, example = value)
        val merged = mergeSlot(existingSlots, slot)
        return Detection(slotName = name, literal = null, slots = merged)
    }

    fun buildIntentKey(userQuery: String, slotValues: Map<String, String>): String {
        var template = normalizeSpaces(userQuery.lowercase())
        // Longest first so "16:30" wins over "16".
        val ordered = slotValues.entries
            .filter { it.value.isNotBlank() }
            .sortedByDescending { it.value.length }
        for ((name, value) in ordered) {
            val needle = normalizeSpaces(value.lowercase())
            if (needle.isEmpty()) continue
            template = template.replace(needle, "{$name}")
        }
        // If a time slot exists but only a numeric fragment was replaced incorrectly,
        // normalize leftover `:MM` after `{time}` — should not happen when value is full HH:MM.
        template = template.replace(Regex("""\{time\}:\d{2}"""), "{time}")
        return template.trim()
    }

    fun extractSlots(
        userQuery: String,
        intentKey: String,
        declared: List<ActionRecipeSlot>,
    ): Map<String, String>? {
        val query = normalizeSpaces(userQuery.lowercase())
        val pattern = intentKeyToRegex(intentKey) ?: return null
        val match = pattern.matchEntire(query) ?: return null
        val values = linkedMapOf<String, String>()
        for ((name, group) in namedGroupValues(match, declared.map { it.name })) {
            if (group.isNotBlank()) values[name] = restoreCasing(userQuery, group)
        }
        // Intent keys without declared slots still need named captures filled.
        val namesInKey = Regex("""\{([^{}]+)\}""").findAll(intentKey).map { it.groupValues[1] }
        for (name in namesInKey) {
            if (values.containsKey(name)) continue
            val captured = runCatching { match.groups[name]?.value }.getOrNull()?.trim().orEmpty()
            if (captured.isNotEmpty()) values[name] = restoreCasing(userQuery, captured)
        }
        if (declared.any { it.required && values[it.name].isNullOrBlank() }) return null
        // Required placeholders in intentKey even without ActionRecipeSlot rows.
        for (name in namesInKey) {
            if (values[name].isNullOrBlank()) return null
        }
        return values
    }

    fun intentKeyToRegex(intentKey: String): Regex? {
        val key = normalizeSpaces(intentKey.lowercase()).ifBlank { return null }
        val sb = StringBuilder("^")
        var i = 0
        while (i < key.length) {
            if (key[i] == '{') {
                val end = key.indexOf('}', i + 1)
                if (end < 0) return null
                val name = key.substring(i + 1, end).trim()
                if (name.isEmpty()) return null
                // Time slots prefer HH:MM; others stay non-greedy .+?
                if (name == "time") {
                    sb.append("(?<").append(name).append(""">(?:[01]?\d|2[0-3]):[0-5]\d)""")
                } else {
                    sb.append("(?<").append(name).append(">.+?)")
                }
                i = end + 1
            } else {
                val next = key.indexOf('{', i).let { if (it < 0) key.length else it }
                sb.append(Regex.escape(key.substring(i, next)))
                i = next
            }
        }
        sb.append("$")
        return runCatching { Regex(sb.toString(), RegexOption.IGNORE_CASE) }.getOrNull()
    }

    private fun namedGroupValues(match: MatchResult, names: List<String>): Map<String, String> {
        val out = linkedMapOf<String, String>()
        for (name in names) {
            val value = runCatching { match.groups[name]?.value }.getOrNull()?.trim().orEmpty()
            if (value.isNotEmpty()) out[name] = value
        }
        return out
    }

    private fun mergeSlot(
        existing: List<ActionRecipeSlot>,
        slot: ActionRecipeSlot,
    ): List<ActionRecipeSlot> {
        val idx = existing.indexOfFirst { it.name == slot.name }
        return if (idx < 0) {
            existing + slot
        } else {
            existing.toMutableList().also { it[idx] = slot }
        }
    }

    private fun containsAsFragment(query: String, value: String): Boolean {
        val q = normalizeSpaces(query.lowercase())
        val v = normalizeSpaces(value.lowercase())
        if (v.length < 2) return false
        return q.contains(v)
    }

    private fun looksLikeTime(value: String): Boolean =
        TIME_HH_MM.containsMatchIn(value.trim())

    /**
     * If [value] is a bare hour (e.g. "16") that appears as the hour of `HH:MM` in [query],
     * return the full time string from the query.
     */
    private fun expandToTimeInQuery(value: String, query: String): String? {
        val trimmed = value.trim()
        if (looksLikeTime(trimmed)) return TIME_HH_MM.find(trimmed)?.value
        if (!PURE_DIGITS.matches(trimmed)) return null
        val q = normalizeSpaces(query)
        for (m in TIME_HH_MM.findAll(q)) {
            val hour = m.groupValues[1]
            if (hour == trimmed || hour.trimStart('0').ifEmpty { "0" } ==
                trimmed.trimStart('0').ifEmpty { "0" }
            ) {
                return m.value
            }
        }
        return null
    }

    private fun looksLikeDuration(value: String): Boolean =
        Regex("""(?i)^\d+\s*(мин|минут|минуты|сек|секунд|ч|час|часа|часов|minutes?|secs?|hours?)?$""")
            .containsMatchIn(value.trim())

    private fun looksLikeQuery(value: String, userQuery: String): Boolean {
        val q = userQuery.lowercase()
        return q.contains("найди") || q.contains("поиск") || q.contains("search")
    }

    private fun looksLikeRecipient(value: String): Boolean {
        val trimmed = value.trim()
        if (trimmed.length !in 2..40) return false
        // Digits, times, and durations are never contact/recipient names.
        if (PURE_DIGITS.matches(trimmed)) return false
        if (looksLikeTime(trimmed)) return false
        if (looksLikeDuration(trimmed)) return false
        if (trimmed.any { it.isDigit() } && trimmed.length > 6) return false
        if (trimmed.any { it.isDigit() }) return false
        return trimmed.split(Regex("\\s+")).size <= 3
    }

    private fun normalizeSpaces(text: String): String =
        text.trim().replace(Regex("\\s+"), " ")

    private fun restoreCasing(original: String, capturedLower: String): String {
        val idx = original.lowercase().indexOf(capturedLower.lowercase())
        if (idx < 0) return capturedLower
        return original.substring(idx, idx + capturedLower.length)
    }
}
