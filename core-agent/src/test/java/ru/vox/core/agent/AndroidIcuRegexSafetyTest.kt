package ru.vox.core.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class AndroidIcuRegexSafetyTest {

    @Test
    fun detectsBareClosingBraceInJsonArrayPattern() {
        val bad = """\[\s*\{\s*"id"\s*:.*?}]"""
        val findings = AndroidIcuRegexSafety.findUnsafeLiterals(bad)
        assertTrue(findings.any { it.char == '}' })
    }

    @Test
    fun allowsEscapedBraceAndBracket() {
        val good = """\[\s*\{\s*"id"\s*:.*?\}\]"""
        assertTrue(AndroidIcuRegexSafety.findUnsafeLiterals(good).isEmpty())
    }

    @Test
    fun allowsQuantifierBraces() {
        assertTrue(AndroidIcuRegexSafety.findUnsafeLiterals("""[ \t]{2,}""").isEmpty())
        assertTrue(AndroidIcuRegexSafety.findUnsafeLiterals("""\n{3,}""").isEmpty())
        assertTrue(AndroidIcuRegexSafety.findUnsafeLiterals("""\d{2}:\d{2}""").isEmpty())
    }

    @Test
    fun allowsCharacterClassMembers() {
        assertTrue(AndroidIcuRegexSafety.findUnsafeLiterals("""[{}\[\]"']+""").isEmpty())
        assertTrue(AndroidIcuRegexSafety.findUnsafeLiterals("""[^\s;,\]]+""").isEmpty())
    }

    @Test
    fun userFacingSpeechSanitizerPatternsAreIcuSafe() {
        try {
            AndroidIcuRegexSafety.assertAndroidIcuSafe(
                UserFacingSpeechSanitizer.PATTERN_SOURCES,
                label = "UserFacingSpeechSanitizer",
            )
        } catch (e: IllegalStateException) {
            fail(e.message)
        }
    }

    @Test
    fun pseudoToolNarrationPatternsAreIcuSafe() {
        try {
            AndroidIcuRegexSafety.assertAndroidIcuSafe(
                PseudoToolNarration.PATTERN_SOURCES,
                label = "PseudoToolNarration",
            )
        } catch (e: IllegalStateException) {
            fail(e.message)
        }
    }

    @Test
    fun userFacingSpeechSanitizerLoadsAndStripsDump() {
        // Class init must not throw PatternSyntaxException (Android ICU crash).
        val raw =
            "Не удалось нажать Отправить. Контекст экрана: pkg=org.telegram.messenger; " +
                "узлы=[btn:«Отправить»]; recovery=[back]. " +
                """[{"id":1,"text":"x"}]"""
        val spoken = UserFacingSpeechSanitizer.forSpeech(raw)
        assertTrue(spoken.isNotBlank())
        assertTrue(!spoken.contains("pkg="))
        assertTrue(!spoken.contains("узлы=["))
    }

    @Test
    fun knownBadPatternDiffersFromFixedSanitizerJsonPattern() {
        val bad = """\[\s*\{\s*"id"\s*:.*?}]"""
        val good = UserFacingSpeechSanitizer.PATTERN_SOURCES.first { it.contains("\"id\"") }
        assertTrue(AndroidIcuRegexSafety.findUnsafeLiterals(bad).isNotEmpty())
        assertEquals(0, AndroidIcuRegexSafety.findUnsafeLiterals(good).size)
    }
}
