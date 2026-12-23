package ru.vox.assistant.i18n

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.regex.Pattern

/**
 * Ensures English default and Russian translations stay in key/format-specifier parity.
 * Reads XML from the module source tree (unit test, no Android runtime).
 */
class StringsParityTest {

    @Test
    fun appStrings_enAndRu_haveSameKeysAndFormatSpecifiers() {
        assertParity(
            en = File("src/main/res/values/strings.xml"),
            ru = File("src/main/res/values-ru/strings.xml"),
        )
    }

    @Test
    fun featureA11yStrings_enAndRu_haveSameKeysAndFormatSpecifiers() {
        val a11yRoot = File("../feature-a11y/src/main/res")
        assertParity(
            en = File(a11yRoot, "values/strings.xml"),
            ru = File(a11yRoot, "values-ru/strings.xml"),
        )
    }

    private fun assertParity(en: File, ru: File) {
        assertTrue("Missing ${en.path}", en.isFile)
        assertTrue("Missing ${ru.path}", ru.isFile)
        val enMap = parseStrings(en.readText())
        val ruMap = parseStrings(ru.readText())
        assertEquals(
            "EN/RU key sets differ. onlyEn=${enMap.keys - ruMap.keys} onlyRu=${ruMap.keys - enMap.keys}",
            enMap.keys,
            ruMap.keys,
        )
        for (key in enMap.keys) {
            assertEquals(
                "Format specifiers mismatch for $key",
                formatSpecifiers(enMap.getValue(key)),
                formatSpecifiers(ruMap.getValue(key)),
            )
        }
    }

    private fun parseStrings(xml: String): Map<String, String> {
        val out = linkedMapOf<String, String>()
        val matcher = STRING_TAG.matcher(xml)
        while (matcher.find()) {
            out[matcher.group(1)] = matcher.group(2)
        }
        return out
    }

    private fun formatSpecifiers(value: String): List<String> {
        val found = mutableListOf<String>()
        val matcher = FORMAT_SPEC.matcher(value)
        while (matcher.find()) {
            found += matcher.group()
        }
        return found.sorted()
    }

    companion object {
        private val STRING_TAG: Pattern =
            Pattern.compile("""<string\s+name="([^"]+)"[^>]*>(.*?)</string>""", Pattern.DOTALL)
        private val FORMAT_SPEC: Pattern =
            Pattern.compile("""%(?:\\d+\\$)?[sd]|%%""")
    }
}
