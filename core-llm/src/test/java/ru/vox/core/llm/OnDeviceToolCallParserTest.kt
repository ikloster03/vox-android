package ru.vox.core.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OnDeviceToolCallParserTest {

    @Test
    fun parsesSingleToolCallTag() {
        val raw = """
            <tool_call>{"name":"open_app","arguments":{"app_name":"Telegram"}}</tool_call>
        """.trimIndent()
        val result = OnDeviceToolCallParser.parse(raw)
        assertEquals(1, result.toolCalls.size)
        assertEquals("open_app", result.toolCalls[0].function.name)
        assertTrue(result.toolCalls[0].function.arguments.contains("Telegram"))
        assertTrue(result.remainingText.isBlank())
    }

    @Test
    fun parsesMultipleToolCallTags() {
        val raw = """
            <tool_call>{"name":"set_alarm","arguments":{"hour":7,"minute":30}}</tool_call>
            <tool_call>{"name":"get_weather","arguments":{"city":"Moscow"}}</tool_call>
        """.trimIndent()
        val result = OnDeviceToolCallParser.parse(raw)
        assertEquals(2, result.toolCalls.size)
        assertEquals("set_alarm", result.toolCalls[0].function.name)
        assertEquals("get_weather", result.toolCalls[1].function.name)
    }

    @Test
    fun plainText_hasNoToolCalls() {
        val result = OnDeviceToolCallParser.parse("Сейчас 16:30, будильник не ставлю.")
        assertTrue(result.toolCalls.isEmpty())
        assertEquals("Сейчас 16:30, будильник не ставлю.", result.remainingText)
    }

    @Test
    fun malformedJsonInsideTag_isSkipped() {
        val raw = """
            Sure.
            <tool_call>{"name":"open_app", arguments: NOT_JSON}</tool_call>
            Done.
        """.trimIndent()
        val result = OnDeviceToolCallParser.parse(raw)
        assertTrue(result.toolCalls.isEmpty())
        assertTrue(result.remainingText.contains("Sure."))
        assertTrue(result.remainingText.contains("Done."))
    }

    @Test
    fun fallsBackToJsonObjectWithoutTags() {
        val raw = """{"name":"create_note","arguments":{"text":"buy milk"}}"""
        val result = OnDeviceToolCallParser.parse(raw)
        assertEquals(1, result.toolCalls.size)
        assertEquals("create_note", result.toolCalls[0].function.name)
    }

    @Test
    fun keepsLeadingTextWhenMixedWithValidTag() {
        val raw = """Ок, открываю.
<tool_call>{"name":"open_app","arguments":{"app_name":"Notes"}}</tool_call>"""
        val result = OnDeviceToolCallParser.parse(raw)
        assertEquals(1, result.toolCalls.size)
        assertTrue(result.remainingText.contains("Ок"))
    }
}
