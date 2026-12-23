package ru.vox.core.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.core.llm.ChatMessage

class ScreenHistoryCompactorTest {

    @Test
    fun compactStaleReadScreens_keepsOnlyLatestFull() {
        val snap1 = """[{"id":1,"text":"A","packageName":"com.google.android.gm"}]"""
        val snap2 = """[{"id":1,"text":"B","packageName":"com.google.android.gm"},{"id":2,"text":"C"}]"""
        val snap3 = """[{"id":1,"text":"D","packageName":"com.google.android.gm"}]"""
        val history = mutableListOf(
            ChatMessage(role = "system", content = "sys"),
            ChatMessage(role = "user", content = "send mail"),
            ChatMessage(role = "assistant", content = null),
            ChatMessage(role = "tool", toolCallId = "1", name = BuiltinTools.READ_SCREEN, content = snap1),
            ChatMessage(role = "assistant", content = null),
            ChatMessage(role = "tool", toolCallId = "2", name = BuiltinTools.READ_SCREEN, content = snap2),
            ChatMessage(role = "assistant", content = null),
            ChatMessage(role = "tool", toolCallId = "3", name = BuiltinTools.READ_SCREEN, content = snap3),
        )

        ScreenHistoryCompactor.compactStaleReadScreens(history)

        val reads = history.filter { it.role == "tool" && it.name == BuiltinTools.READ_SCREEN }
        assertEquals(3, reads.size)
        assertTrue(ScreenHistoryCompactor.isAlreadyStalePlaceholder(reads[0].content!!))
        assertTrue(ScreenHistoryCompactor.isAlreadyStalePlaceholder(reads[1].content!!))
        assertEquals(snap3, reads[2].content)
        assertTrue(reads[0].content!!.contains("com.google.android.gm"))
        assertTrue(reads[0].content!!.contains("replaced by newer snapshot"))
        assertFalse(ScreenHistoryCompactor.isAlreadyStalePlaceholder(snap3))
    }

    @Test
    fun compact_noopWhenSingleReadScreen() {
        val snap = """[{"id":1,"packageName":"com.android.deskclock"}]"""
        val history = mutableListOf(
            ChatMessage(role = "tool", toolCallId = "1", name = BuiltinTools.READ_SCREEN, content = snap),
        )
        ScreenHistoryCompactor.compactStaleReadScreens(history)
        assertEquals(snap, history[0].content)
    }
}
