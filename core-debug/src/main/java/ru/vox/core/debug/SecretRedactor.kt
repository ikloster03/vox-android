package ru.vox.core.debug

/**
 * Strips API keys, bearer tokens, and Authorization headers from diagnostic text.
 */
object SecretRedactor {
    private val patterns: List<Regex> = listOf(
        Regex("""(?i)(authorization\s*[:=]\s*)(bearer\s+)?\S+"""),
        Regex("""(?i)(bearer\s+)[A-Za-z0-9._\-+=/]+"""),
        Regex("""(?i)(["']?api[_-]?key["']?\s*[:=]\s*["']?)[^"'\s,}&]+"""),
        Regex("""(?i)(x-api-key\s*[:=]\s*)\S+"""),
        Regex("""(?i)(token\s*[:=]\s*["']?)[A-Za-z0-9._\-+=/]{8,}"""),
    )

    fun redact(input: String): String {
        var result = input
        for (pattern in patterns) {
            result = pattern.replace(result) { match ->
                val prefix = match.groupValues.getOrNull(1).orEmpty()
                val bearer = match.groupValues.getOrNull(2).orEmpty()
                when {
                    pattern.pattern.contains("authorization", ignoreCase = true) ->
                        "${prefix}${bearer}***"
                    pattern.pattern.contains("bearer", ignoreCase = true) ->
                        "${match.groupValues[1]}***"
                    else -> "${match.groupValues[1]}***"
                }
            }
        }
        return result
    }
}
