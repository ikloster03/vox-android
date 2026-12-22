package ru.vox.assistant.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ActionMemoryStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun store(): ActionMemoryStore =
        ActionMemoryStore(File(tmp.root, ActionMemoryStore.FILE_NAME))

    @Test
    fun upsert_persistsAcrossReload() {
        val file = File(tmp.root, ActionMemoryStore.FILE_NAME)
        val first = ActionMemoryStore(file)
        val saved = first.upsert(
            ActionRecipe(
                id = "r1",
                title = "Написать маме",
                packageName = "org.telegram.messenger",
                appLabel = "Telegram",
                enabled = true,
                steps = listOf(
                    ActionRecipeStep(
                        ordinal = 0,
                        actionType = "click",
                        humanLabel = "Чат",
                        selector = ActionNodeSelector(
                            packageName = "org.telegram.messenger",
                            viewId = "chat",
                            clickable = true,
                        ),
                    ),
                ),
                createdAt = 10L,
                updatedAt = 10L,
            ),
            nowMs = 20L,
        )
        assertEquals("r1", saved.id)
        assertEquals(20L, saved.updatedAt)

        val reloaded = ActionMemoryStore(file)
        val found = reloaded.findById("r1")
        assertNotNull(found)
        assertEquals("Написать маме", found!!.title)
        assertEquals("Telegram", found.appLabel)
        assertEquals(1, found.steps.size)
        assertEquals("chat", found.steps.single().selector.viewId)
        assertTrue(found.enabled)
    }

    @Test
    fun setEnabled_and_rename_updateSameId() {
        val s = store()
        s.upsert(
            ActionRecipe(id = "a", title = "Старое", enabled = true),
            nowMs = 1L,
        )
        val renamed = s.rename("a", "Новое", nowMs = 2L)
        assertEquals("Новое", renamed!!.title)
        assertEquals(2L, renamed.updatedAt)

        val disabled = s.setEnabled("a", enabled = false, nowMs = 3L)
        assertFalse(disabled!!.enabled)
        assertEquals(3L, disabled.updatedAt)
        assertEquals("Новое", disabled.title)

        assertNull(s.rename("missing", "x"))
        assertNull(s.setEnabled("missing", true))
        assertNull(s.rename("a", "   "))
    }

    @Test
    fun deleteById_removesOnlyTarget() {
        val s = store()
        s.upsert(ActionRecipe(id = "1", title = "Один"))
        s.upsert(ActionRecipe(id = "2", title = "Два"))
        assertTrue(s.deleteById("1"))
        assertFalse(s.deleteById("1"))
        assertEquals(listOf("2"), s.list().map { it.id })
    }
}
