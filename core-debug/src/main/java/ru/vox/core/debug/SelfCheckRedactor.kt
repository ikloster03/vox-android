package ru.vox.core.debug

/**
 * Strict PII / secret scrubber for on-device Self-Check report export.
 * Keeps technical tags, package names, status codes, and stack frames readable.
 */
object SelfCheckRedactor {

    private val email =
        Regex("""[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}""")

    /** Phone-like digit runs; spaces/dashes only (never newlines — avoid eating report lines). */
    private val phone =
        Regex(
            """(?<![A-Za-z0-9_])(?:\+?\d{1,3}[ \-.]*)?(?:\(?\d{2,4}\)?[ \-.]*)?\d{3}[ \-.]?\d{2,4}[ \-.]?\d{2,4}(?![A-Za-z0-9_])""",
        )

    private val ipv4 =
        Regex("""\b(?:(?:25[0-5]|2[0-4]\d|1?\d?\d)\.){3}(?:25[0-5]|2[0-4]\d|1?\d?\d)\b""")

    private val url =
        Regex("""(?i)\b((?:https?|wss?)://)([^/\s?#]+)(/[^\s]*)?""")

    private val skKey =
        Regex("""\bsk-[A-Za-z0-9_\-]{8,}\b""")

    private val bearerLoose =
        Regex("""(?i)\bBearer\s+[A-Za-z0-9._\-+=/]{8,}""")

    private val cookieHeader =
        Regex("""(?i)(Cookie\s*[:=]\s*)\S+""")

    private val mcpSecret =
        Regex("""(?i)((?:mcp[_-]?|server[_-]?)?(?:secret|token|password|credential)\s*[:=]\s*["']?)[^"'\s,}&]+""")

    private val userPath =
        Regex(
            """(?i)(?:/storage/emulated/\d+/[^\s]+|/data/data/[^\s]+|/sdcard/[^\s]+|file:///storage/[^\s]+)""",
        )

    private val quotedText =
        Regex("""(?:"([^"\n]{3,120})"|«([^»\n]{3,120})»|'([^'\n]{3,120})')""")

    private val memoryFactLine =
        Regex("""(?im)^(?:\s*(?:[-*]|\d+[.)])\s*)?(?:fact|memory|факт)\s*[:=]\s*.+$""")

    private val recipeLine =
        Regex("""(?im)^(?:\s*(?:[-*]|\d+[.)])\s*)?(?:recipe|trigger|рецепт|триггер)\s*[:=]\s*.+$""")

    private val chatTurnLine =
        Regex("""(?im)^(?:\s*(?:[-*]|\d+[.)])\s*)?(?:user|assistant|human|prompt|chat)\s*[:=]\s*.+$""")

    private val contactSmsLine =
        Regex(
            """(?im)^(?:\s*(?:[-*]|\d+[.)])\s*)?(?:contact|sms|calendar|note_title|task_title|контакт|смс)\s*[:=]\s*.+$""",
        )

    /**
     * Redacts PII and secrets from [input]. Safe technical diagnostics remain.
     */
    fun redact(input: String): String {
        if (input.isEmpty()) return input
        var result = SecretRedactor.redact(input)
        result = memoryFactLine.replace(result) { "[REDACTED_MEMORY]" }
        result = recipeLine.replace(result) { "[REDACTED_RECIPE]" }
        result = chatTurnLine.replace(result) { "[REDACTED_CHAT]" }
        result = contactSmsLine.replace(result) { "[REDACTED_PII_FIELD]" }
        result = skKey.replace(result, "sk-[REDACTED]")
        result = bearerLoose.replace(result, "Bearer [REDACTED]")
        result = cookieHeader.replace(result) { "${it.groupValues[1]}[REDACTED]" }
        result = mcpSecret.replace(result) { "${it.groupValues[1]}[REDACTED]" }
        result = url.replace(result) { match ->
            val scheme = match.groupValues[1]
            val host = match.groupValues[2]
            val path = match.groupValues.getOrNull(3).orEmpty()
            if (path.isBlank() || path == "/") {
                "$scheme$host/"
            } else {
                "$scheme$host/[REDACTED]"
            }
        }
        result = email.replace(result, "[REDACTED_EMAIL]")
        result = ipv4.replace(result, "[REDACTED_IP]")
        result = userPath.replace(result, "[REDACTED_PATH]")
        result = phone.replace(result) { match ->
            val digits = match.value.filter { it.isDigit() }
            if (digits.length in 7..15) "[REDACTED_PHONE]" else match.value
        }
        result = quotedText.replace(result) { match ->
            val inner = match.groupValues.drop(1).firstOrNull { it.isNotBlank() }.orEmpty()
            if (looksPersonalQuote(inner)) {
                when {
                    match.value.startsWith("«") -> "«[REDACTED]»"
                    match.value.startsWith("'") -> "'[REDACTED]'"
                    else -> "\"[REDACTED]\""
                }
            } else {
                match.value
            }
        }
        return result
    }

    /**
     * True when a quoted fragment looks like personal / conversational text
     * rather than a technical identifier (package, status code, class name).
     */
    internal fun looksPersonalQuote(text: String): Boolean {
        val t = text.trim()
        if (t.isEmpty()) return false
        if (t.matches(Regex("""^[A-Za-z0-9_./\-+=]+$"""))) return false
        if (t.matches(Regex("""(?i)^(pass|fail|warn|skip|pending|running|ok|error|null|true|false)$"""))) {
            return false
        }
        if (t.contains('.') && !t.contains(' ') && t.length < 80) {
            // package or FQCN
            if (t.matches(Regex("""^[A-Za-z0-9_$.]+$"""))) return false
        }
        val hasCyrillic = t.any { it in '\u0400'..'\u04FF' }
        val hasSpace = t.contains(' ')
        val hasLetter = t.any { it.isLetter() }
        return hasLetter && (hasCyrillic || hasSpace || t.length >= 12)
    }
}
