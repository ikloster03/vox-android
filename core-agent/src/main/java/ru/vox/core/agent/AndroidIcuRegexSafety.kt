package ru.vox.core.agent

/**
 * Detects regex source fragments that JVM often accepts but Android ICU
 * (`com.android.icu.util.regex.PatternNative`) rejects — notably unescaped
 * literal `}` / `]` outside a character class or quantifier.
 *
 * This is a conservative static scan of the pattern *source string*, not a
 * full regex parser. False positives are possible for exotic constructs;
 * prefer escaping literals when unsure.
 */
object AndroidIcuRegexSafety {

    data class Finding(
        val pattern: String,
        val index: Int,
        val char: Char,
        val reason: String,
    )

    // Matched from the character after `{` — do not use ^ (find(startIndex) is not anchored).
    private val QUANTIFIER_BODY = Regex("""\d+(?:,\d*)?}""")

    /**
     * Returns findings for bare literal `}` / `]` that are not escaped, not
     * inside a character class `[...]`, and not closing a `{n,m}` quantifier.
     */
    fun findUnsafeLiterals(pattern: String): List<Finding> {
        val findings = mutableListOf<Finding>()
        var i = 0
        var inClass = false
        while (i < pattern.length) {
            val c = pattern[i]
            if (c == '\\') {
                i += 2
                continue
            }
            if (!inClass && c == '[') {
                inClass = true
                i++
                // `]` immediately after `[` or `[^` is a literal member of the class.
                if (i < pattern.length && pattern[i] == '^') i++
                if (i < pattern.length && pattern[i] == ']') i++
                continue
            }
            if (inClass && c == ']') {
                inClass = false
                i++
                continue
            }
            if (!inClass && c == '{') {
                val body = QUANTIFIER_BODY.find(pattern, i + 1)
                if (body != null && body.range.first == i + 1) {
                    i = body.range.last + 1
                    continue
                }
            }
            if (!inClass && (c == '}' || c == ']')) {
                findings += Finding(
                    pattern = pattern,
                    index = i,
                    char = c,
                    reason = "unescaped literal '$c' outside character class " +
                        "(Android ICU requires \\$c)",
                )
            }
            i++
        }
        return findings
    }

    fun assertAndroidIcuSafe(patterns: Iterable<String>, label: String = "regex") {
        val all = patterns.flatMap { findUnsafeLiterals(it) }
        check(all.isEmpty()) {
            buildString {
                append(label)
                append(" has Android-ICU-unsafe literals:\n")
                all.forEach { f ->
                    append("- index=")
                    append(f.index)
                    append(" '")
                    append(f.char)
                    append("': ")
                    append(f.reason)
                    append("\n  pattern=")
                    append(f.pattern)
                    append('\n')
                }
            }
        }
    }
}
