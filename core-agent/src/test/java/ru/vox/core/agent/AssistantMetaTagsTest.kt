package ru.vox.core.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantMetaTagsTest {

    @Test
    fun stripsToolsUsedAndPastActionTags() {
        val input =
            "Заметки открыты. [tools_used: open_app]\n" +
                "[past_action_completed — при повторе команды вызови инструмент заново]"
        assertTrue(AssistantMetaTags.containsMetaTags(input))
        assertEquals("Заметки открыты.", AssistantMetaTags.strip(input))
    }

    @Test
    fun stripsMultipleToolNames() {
        val input =
            "В заметке теперь: «Привет». [tools_used: read_screen, ui_action, read_screen]"
        assertEquals(
            "В заметке теперь: «Привет».",
            AssistantMetaTags.strip(input),
        )
    }

    @Test
    fun leavesCleanTextUntouched() {
        assertFalse(AssistantMetaTags.containsMetaTags("На экране настройки."))
        assertEquals("На экране настройки.", AssistantMetaTags.strip("На экране настройки."))
    }
}
