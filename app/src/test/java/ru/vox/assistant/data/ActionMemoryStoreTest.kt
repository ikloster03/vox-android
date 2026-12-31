package ru.vox.assistant.data

import java.io.File
import kotlinx.coroutines.runBlocking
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

    private fun store(): ActionMemoryStore = runBlocking {
        ActionMemoryStore(File(tmp.root, ActionMemoryStore.FILE_NAME)).also { it.load() }
    }

    @Test
    fun damagedFileCannotBeOverwrittenByANewEntry() = runBlocking {
        val file = File(tmp.root, ActionMemoryStore.FILE_NAME).apply { writeText("{broken") }
        val store = ActionMemoryStore(file)
        store.load()
        assertTrue(store.loadState.value is ru.vox.core.data.storage.StorageLoadState.Failed)
        assertTrue(runCatching { store.upsert(ActionRecipe(id = "one", title = "One")) }.isFailure)
        assertEquals("{broken", file.readText())
    }

    @Test
    fun upsert_persistsAcrossReload() = runBlocking {
        val file = File(tmp.root, ActionMemoryStore.FILE_NAME)
        val first = runBlocking { ActionMemoryStore(file).also { it.load() } }
        val saved = first.upsert(
            ActionRecipe(
                id = "r1",
                title = "Написать маме",
                packageName = "org.telegram.messenger",
                appLabel = "Telegram",
                intentKey = "напиши {recipient} {text}",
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
                slots = listOf(ActionRecipeSlot(name = "text", example = "привет")),
                successCount = 2,
                appVersionCode = 99L,
                createdAt = 10L,
                updatedAt = 10L,
            ),
            nowMs = 20L,
        )
        assertEquals("r1", saved.id)
        assertEquals(20L, saved.updatedAt)

        val reloaded = runBlocking { ActionMemoryStore(file).also { it.load() } }
        val found = reloaded.findById("r1")
        assertNotNull(found)
        assertEquals("Написать маме", found!!.title)
        assertEquals("Telegram", found.appLabel)
        assertEquals("напиши {recipient} {text}", found.intentKey)
        assertEquals(1, found.steps.size)
        assertEquals("chat", found.steps.single().selector.viewId)
        assertEquals(1, found.slots.size)
        assertEquals(2, found.successCount)
        assertEquals(99L, found.appVersionCode)
        assertTrue(found.enabled)
    }

    @Test
    fun legacyJson_withoutNewFields_loadsWithDefaults() {
        val file = File(tmp.root, ActionMemoryStore.FILE_NAME)
        file.writeText(
            """
            {
              "recipes": [
                {
                  "id": "legacy",
                  "title": "Старый",
                  "packageName": "com.example",
                  "appLabel": "Example",
                  "enabled": true,
                  "steps": [],
                  "createdAt": 1,
                  "updatedAt": 1
                }
              ]
            }
            """.trimIndent(),
        )
        val loaded = runBlocking { ActionMemoryStore(file).also { it.load() } }.findById("legacy")
        assertNotNull(loaded)
        assertEquals("", loaded!!.intentKey)
        assertEquals(0, loaded.successCount)
        assertEquals(0, loaded.failCount)
        assertEquals(0L, loaded.appVersionCode)
        assertTrue(loaded.slots.isEmpty())
    }

    @Test
    fun setEnabled_and_rename_updateSameId() = runBlocking {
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
    fun deleteById_removesOnlyTarget() = runBlocking {
        val s = store()
        s.upsert(ActionRecipe(id = "1", title = "Один"))
        s.upsert(ActionRecipe(id = "2", title = "Два"))
        assertTrue(s.deleteById("1"))
        assertFalse(s.deleteById("1"))
        assertEquals(listOf("2"), s.list().map { it.id })
    }

    @Test
    fun recordFailure_disablesAtThree() = runBlocking {
        val s = store()
        s.upsert(ActionRecipe(id = "f", title = "Flaky", enabled = true, failCount = 0))
        assertTrue(s.recordFailure("f")!!.enabled)
        assertEquals(1, s.findById("f")!!.failCount)
        assertTrue(s.recordFailure("f")!!.enabled)
        val third = s.recordFailure("f")!!
        assertEquals(3, third.failCount)
        assertFalse(third.enabled)
    }

    @Test
    fun recordSuccess_and_heal_resetFailCount() = runBlocking {
        val s = store()
        s.upsert(
            ActionRecipe(
                id = "h",
                title = "Heal me",
                enabled = false,
                failCount = 3,
                successCount = 1,
                steps = emptyList(),
            ),
        )
        val ok = s.recordSuccess("h")!!
        assertEquals(0, ok.failCount)
        assertEquals(2, ok.successCount)
        assertTrue(ok.enabled)

        s.recordFailure("h")
        val healed = s.heal(
            id = "h",
            steps = listOf(
                ActionRecipeStep(ordinal = 0, actionType = "click", humanLabel = "Кнопка"),
            ),
            slots = listOf(ActionRecipeSlot(name = "text", example = "hi")),
            intentKey = "скажи {text}",
            packageName = "com.app",
            appLabel = "App",
            appVersionCode = 7L,
        )!!
        assertEquals(0, healed.failCount)
        assertEquals(1, healed.steps.size)
        assertEquals(7L, healed.appVersionCode)
        assertTrue(healed.enabled)
    }

    @Test
    fun manualReenable_clearsFailCount() = runBlocking {
        val s = store()
        s.upsert(ActionRecipe(id = "m", title = "M", enabled = false, failCount = 3))
        val enabled = s.setEnabled("m", true)!!
        assertTrue(enabled.enabled)
        assertEquals(0, enabled.failCount)
    }
}
