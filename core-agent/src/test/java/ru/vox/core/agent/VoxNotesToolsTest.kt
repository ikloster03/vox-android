package ru.vox.core.agent

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoxNotesToolsTest {

    @Test
    fun registry_containsAllTenTools() {
        val tools = VoxNotesTools.tools()
        assertEquals(VoxNotesTools.ALL_NAMES, tools.map { it.name }.toSet())
        assertEquals(10, tools.size)
    }

    @Test
    fun delete_isSensitive_others_areSafe() {
        val byName = VoxNotesTools.tools().associateBy { it.name }
        assertEquals(ToolSensitivity.SENSITIVE, byName[VoxNotesTools.DELETE]!!.sensitivity)
        for (name in VoxNotesTools.ALL_NAMES - VoxNotesTools.DELETE) {
            assertEquals(name, ToolSensitivity.SAFE, byName[name]!!.sensitivity)
        }
    }

    @Test
    fun confirmationGuard_blocksDeleteAndNotebooksDelete() {
        val guard = ConfirmationGuard()
        val tools = VoxNotesTools.tools().associateBy { it.name }
        assertEquals(
            ConfirmationGuard.Decision.AWAIT_CONFIRMATION,
            guard.beforeExecute(
                tools[VoxNotesTools.DELETE]!!,
                """{"note_id_or_title":"x"}""",
                "delete",
            ),
        )
        guard.clear()
        assertEquals(
            ConfirmationGuard.Decision.AWAIT_CONFIRMATION,
            guard.beforeExecute(
                tools[VoxNotesTools.NOTEBOOKS]!!,
                """{"action":"delete","name":"Home"}""",
                "delete notebook",
            ),
        )
        guard.clear()
        assertEquals(
            ConfirmationGuard.Decision.ALLOW,
            guard.beforeExecute(
                tools[VoxNotesTools.NOTEBOOKS]!!,
                """{"action":"list"}""",
                "list",
            ),
        )
        assertEquals(
            ConfirmationGuard.Decision.ALLOW,
            guard.beforeExecute(
                tools[VoxNotesTools.CREATE]!!,
                """{"title":"Idea"}""",
                "create",
            ),
        )
    }

    @Test
    fun create_invokesBridge() = runBlocking {
        var seen: String? = null
        val tool = VoxNotesTools.tools(
            create = { title, _, _, _ ->
                seen = title
                ToolResult.Ok("ok:$title")
            },
        ).first { it.name == VoxNotesTools.CREATE }
        val result = tool.execute("""{"title":"Idea"}""", ToolContext())
        assertTrue(result is ToolResult.Ok)
        assertEquals("Idea", seen)
    }

    @Test
    fun isNotebooksDelete_parsesAction() {
        assertTrue(VoxNotesTools.isNotebooksDelete("""{"action":"delete","name":"A"}"""))
        assertTrue(VoxNotesTools.isNotebooksDelete("""{"action":"DELETE"}"""))
        assertFalse(VoxNotesTools.isNotebooksDelete("""{"action":"list"}"""))
        assertFalse(VoxNotesTools.isNotebooksDelete("{}"))
    }

    @Test
    fun formatter_describesVoxNotes() {
        assertTrue(
            ToolCallFormatter.describeForUser(
                VoxNotesTools.CREATE,
                """{"title":"Idea"}""",
            ).contains("Idea"),
        )
        assertNotNull(
            ToolCallFormatter.describeForUser(
                VoxNotesTools.DELETE,
                """{"note_id_or_title":"1"}""",
            ),
        )
        assertTrue(
            ToolCallFormatter.describeForUser(
                VoxNotesTools.NOTEBOOKS,
                """{"action":"delete","name":"Work"}""",
            ).contains("Work"),
        )
    }

    @Test
    fun voiceCursor_openAndNavigate() {
        val cursor = NoteVoiceCursorState()
        assertEquals(null, cursor.getActiveNoteId())
        cursor.open(42L)
        assertEquals(42L, cursor.getActiveNoteId())
        assertEquals(1, cursor.getParagraphIndex())
        cursor.setParagraph(3)
        assertEquals(3, cursor.getParagraphIndex())
        cursor.reset()
        assertEquals(null, cursor.getActiveNoteId())
        assertEquals(1, cursor.getParagraphIndex())
    }
}
