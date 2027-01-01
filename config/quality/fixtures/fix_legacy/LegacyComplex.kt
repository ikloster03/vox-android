package fixtures.legacy

/**
 * Fixed legacy finding: method is now simple. The matching baseline exemption
 * can be removed without reformatting unrelated sources.
 */
class LegacyComplex {
    fun legacyHotspot(input: Int): Int = input + 1
}
