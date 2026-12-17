package ru.vox.assistant.device

/**
 * Case-insensitive Russian morphological / fuzzy contact name matching.
 * Handles cases like «маме»/«маму» → «Мама», «папе» → «Папа», «жене»/«наде» → «Надя».
 */
object ContactMatcher {

    data class Contact(
        val displayName: String,
        val phoneNumber: String,
    )

    data class Match(
        val contact: Contact,
        val score: Int,
    )

    private val PHONE_CHARS = Regex("""[\d+*#]+""")
    private val NON_PHONE = Regex("""[^\d+*#]""")

    /** True when [input] looks like a dialable phone number rather than a name. */
    fun looksLikePhoneNumber(input: String): Boolean {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return false
        val digits = trimmed.filter { it.isDigit() }
        if (digits.length < 3) return false
        val withoutSeparators = trimmed.replace(Regex("""[\s\-().]"""), "")
        return withoutSeparators.matches(Regex("""^\+?[\d*#]+$"""))
    }

    fun normalizePhone(input: String): String {
        val trimmed = input.trim()
        val hasPlus = trimmed.startsWith("+")
        val digits = trimmed.filter { it.isDigit() || it == '*' || it == '#' }
        return if (hasPlus) "+$digits" else digits
    }

    fun normalizeName(value: String): String =
        value.trim().lowercase(java.util.Locale.getDefault())
            .replace('ё', 'е')
            .replace(Regex("""\s+"""), " ")

    /**
     * Strip common Russian case endings so «маме»/«маму»/«мамой» align with «мама».
     */
    fun stemRussian(value: String): String {
        val n = normalizeName(value)
        if (n.length < 3) return n
        val endings = listOf(
            "ами", "ями", "ого", "ему", "ому", "ыми", "ими",
            "ой", "ей", "ий", "ый", "ая", "яя", "ое", "ее",
            "ам", "ям", "ом", "ем", "ах", "ях", "ую", "юю",
            "а", "я", "у", "ю", "ы", "и", "е", "о",
        )
        for (ending in endings.sortedByDescending { it.length }) {
            if (n.length - ending.length >= 2 && n.endsWith(ending)) {
                return n.removeSuffix(ending)
            }
        }
        return n
    }

    /**
     * Resolve [query] against contacts. Phone-like input returns a synthetic contact.
     */
    fun resolve(query: String, contacts: List<Contact>): Contact? {
        if (query.isBlank()) return null
        if (looksLikePhoneNumber(query)) {
            return Contact(displayName = normalizePhone(query), phoneNumber = normalizePhone(query))
        }
        if (contacts.isEmpty()) return null
        val scored = contacts.mapNotNull { contact ->
            score(query, contact)?.let { Match(contact, it) }
        }.sortedByDescending { it.score }
        return scored.firstOrNull()?.contact
    }

    fun score(query: String, contact: Contact): Int? {
        val q = normalizeName(query)
        val qStem = stemRussian(q)
        val name = normalizeName(contact.displayName)
        val nameStem = stemRussian(name)
        val phone = normalizePhone(contact.phoneNumber)

        return when {
            name == q -> 100
            nameStem == qStem && qStem.length >= 2 -> 95
            name.startsWith(q) || q.startsWith(name) -> 85
            nameStem.startsWith(qStem) || qStem.startsWith(nameStem) -> 80
            name.contains(q) || q.contains(name) -> 70
            nameStem.contains(qStem) || qStem.contains(nameStem) -> 65
            phone.isNotEmpty() && (phone.contains(q.filter { it.isDigit() }) && q.any { it.isDigit() }) -> 60
            q.length >= 3 && levenshtein(nameStem, qStem) <= 2 -> 50
            else -> null
        }
    }

    private fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val prev = IntArray(b.length + 1) { it }
        val cur = IntArray(b.length + 1)
        for (i in a.indices) {
            cur[0] = i + 1
            for (j in b.indices) {
                val cost = if (a[i] == b[j]) 0 else 1
                cur[j + 1] = minOf(cur[j] + 1, prev[j + 1] + 1, prev[j] + cost)
            }
            for (j in prev.indices) prev[j] = cur[j]
        }
        return prev[b.length]
    }
}
