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

    @Test
    fun compactEmbeddedScreens_fromUiActionAndWaitFor() {
        val screen1 = """[{"id":1,"text":"A","packageName":"com.app"}]"""
        val screen2 = """[{"id":1,"text":"B","packageName":"com.app"},{"id":2,"text":"C"}]"""
        val screen3 = """[{"id":1,"text":"C","packageName":"com.app"}]"""
        val uiAction1 =
            """{"message":"clicked","outcome":"sent","window_changed":true,"app_changed":false,"screen":$screen1}"""
        val waitFor1 =
            """{"matched":true,"elapsed_ms":200,"package_name":"com.app","matched_node_id":1,"screen":$screen2}"""
        val openApp1 =
            """{"message":"opened","outcome":"sent","window_changed":true,"app_changed":true,"screen":$screen3}"""

        val history = mutableListOf(
            ChatMessage(role = "tool", toolCallId = "1", name = BuiltinTools.UI_ACTION, content = uiAction1),
            ChatMessage(role = "tool", toolCallId = "2", name = BuiltinTools.WAIT_FOR, content = waitFor1),
            ChatMessage(role = "tool", toolCallId = "3", name = BuiltinTools.OPEN_APP, content = openApp1),
        )

        ScreenHistoryCompactor.compactStaleScreens(history)

        val first = history[0].content!!
        val second = history[1].content!!
        val third = history[2].content!!
        assertTrue(first.contains("\"screen\""))
        assertTrue(first.contains("[stale screen snapshot:"))
        assertTrue(first.contains("com.app"))
        assertTrue(second.contains("[stale screen snapshot:"))
        // Latest keeps full screen
        assertTrue(third.contains("\"text\":\"C\""))
        assertFalse(third.contains("[stale screen snapshot:"))
        // Older embedded screens are no longer treated as compactable live screens
        assertFalse(
            ScreenHistoryCompactor.hasCompactableScreen(first, BuiltinTools.UI_ACTION),
        )
    }

    @Test
    fun compactMixedReadScreenAndUiAction() {
        val snap = """[{"id":1,"packageName":"com.clock"}]"""
        val ui =
            """{"message":"ok","outcome":"sent","window_changed":false,"app_changed":false,"screen":$snap}"""
        val newer = """[{"id":1,"text":"New","packageName":"com.clock"}]"""
        val history = mutableListOf(
            ChatMessage(role = "tool", toolCallId = "1", name = BuiltinTools.UI_ACTION, content = ui),
            ChatMessage(role = "tool", toolCallId = "2", name = BuiltinTools.READ_SCREEN, content = newer),
        )
        ScreenHistoryCompactor.compactStaleScreens(history)
        assertTrue(history[0].content!!.contains("[stale screen snapshot:"))
        assertEquals(newer, history[1].content)
    }
}
