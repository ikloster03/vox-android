package ru.vox.assistant.data.notes

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.core.agent.ToolResult
import ru.vox.core.data.notes.InMemoryVoxNotesStore

class VoxNotesAgentBridgeTest {
    private val store = InMemoryVoxNotesStore(clock = { 1_700_000_000_000L })
    private val bridge = VoxNotesAgentBridge(store)

    @Test
    fun create_list_open_read_edit_roundTrip() = runBlocking {
        val created = bridge.create("Встреча", "Абзац один.\n\nАбзац два.", "Работа", true)
        assertTrue(created is ToolResult.Ok)

        val list = bridge.list("Работа", null)
        assertTrue((list as ToolResult.Ok).output.contains("Встреча"))

        val open = bridge.open("Встреча") as ToolResult.Ok
        assertTrue(open.output.contains("Абзацев: 2"))

        val next = bridge.read(null, "next", null, null) as ToolResult.Ok
        assertTrue(next.output.contains("Абзац два"))

        val edited = bridge.edit(
            null,
            "replace_paragraph",
            "Абзац два обновлён",
            null,
            2,
            null,
        ) as ToolResult.Ok
        assertTrue(edited.output.contains("replace_paragraph"))

        val search = bridge.search("обновлён", null, null) as ToolResult.Ok
        assertTrue(search.output.contains("абз.2") || search.output.contains("2"))
    }

    @Test
    fun notebooks_renameAndDelete() = runBlocking {
        bridge.notebooks("create", "Дом", null)
        val renamed = bridge.notebooks("rename", "Дом", "Домашнее") as ToolResult.Ok
        assertTrue(renamed.output.contains("Домашнее"))
        bridge.create("Список", "молоко", "Домашнее", false)
        val deleted = bridge.notebooks("delete", "Домашнее", null) as ToolResult.Ok
        assertTrue(deleted.output.contains("Домашнее"))
        assertEquals(null, store.listNotes().first().notebookId)
    }

    @Test
    fun delete_note() = runBlocking {
        bridge.create("Черновик", "x", null, false)
        val result = bridge.delete("Черновик")
        assertTrue(result is ToolResult.Ok)
        assertTrue(store.listNotes().isEmpty())
    }
}
