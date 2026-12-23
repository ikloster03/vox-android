package ru.vox.assistant.appfunctions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppFunctionsJsonParamsTest {

    @Test
    fun parse_typedTopLevelFields() {
        val bag = AppFunctionsJsonParams.parse(
            """{"title":"Hi","count":2,"ratio":1.5,"done":true}""",
        )
        assertEquals(listOf("Hi"), bag.strings["title"])
        assertEquals(listOf(2L), bag.longs["count"])
        assertEquals(listOf(1.5), bag.doubles["ratio"])
        assertEquals(listOf(true), bag.booleans["done"])
    }

    @Test
    fun parse_blank_returnsEmpty() {
        val bag = AppFunctionsJsonParams.parse("  ")
        assertTrue(bag.strings.isEmpty())
        assertTrue(bag.longs.isEmpty())
    }
}
