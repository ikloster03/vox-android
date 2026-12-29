package ru.vox.core.audio.tinyasr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TinyAsrEventParserTest {

    @Test
    fun parse_commitAndPartialAndEou() {
        val json = """
            [
              {"type":"commit","words":[{"text":"Привет,","start":0.1,"end":0.4}]},
              {"type":"partial","open":[{"text":"мир","join":false}],"tail":[{"text":"...","join":true}]},
              {"type":"eou","at":1.2,"p":0.91}
            ]
        """.trimIndent()
        val events = TinyAsrEventParser.parseEvents(json)
        assertEquals(3, events.size)
        val commit = events[0] as TinyAsrEventParser.Event.Commit
        assertEquals("Привет,", TinyAsrEventParser.wordsToText(commit.words))
        val partial = events[1] as TinyAsrEventParser.Event.Partial
        assertEquals("мир...", TinyAsrEventParser.wordsToText(partial.open + partial.tail))
        val eou = events[2] as TinyAsrEventParser.Event.EndOfUtterance
        assertEquals(0.91, eou.p, 0.001)
    }

    @Test
    fun parse_emptyAndNull() {
        assertTrue(TinyAsrEventParser.parseEvents(null).isEmpty())
        assertTrue(TinyAsrEventParser.parseEvents("").isEmpty())
        assertTrue(TinyAsrEventParser.parseEvents("[]").isEmpty())
    }

    @Test
    fun wordsToText_respectsJoin() {
        val words = listOf(
            TinyAsrEventParser.Word("Hello", join = false),
            TinyAsrEventParser.Word(",", join = true),
            TinyAsrEventParser.Word("world", join = false),
        )
        assertEquals("Hello, world", TinyAsrEventParser.wordsToText(words))
    }
}
