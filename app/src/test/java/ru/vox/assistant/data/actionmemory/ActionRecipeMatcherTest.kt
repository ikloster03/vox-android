package ru.vox.assistant.data.actionmemory

import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ru.vox.assistant.data.ActionMemoryStore
import ru.vox.assistant.data.ActionRecipe
import ru.vox.assistant.data.ActionRecipeSlot
import ru.vox.assistant.data.ActionRecipeStep
import ru.vox.assistant.data.defaultapps.DefaultAppCategory
import ru.vox.assistant.data.defaultapps.DefaultAppSelection

class ActionRecipeMatcherTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun store() = ActionMemoryStore(File(tmp.root, "action_memory.json"))

    @Test
    fun findMatch_extractsSlots_andPrefersDefaultApp() = runBlocking {
        val store = store()
        store.upsert(
            ActionRecipe(
                id = "tg",
                title = "Написать",
                packageName = "org.telegram.messenger",
                appLabel = "Telegram",
                intentKey = "напиши {recipient} {text}",
                enabled = true,
                steps = listOf(
                    ActionRecipeStep(ordinal = 0, actionType = "open_app", humanLabel = "Telegram"),
                    ActionRecipeStep(
                        ordinal = 1,
                        actionType = "set_text",
                        humanLabel = "Текст",
                        slotName = "text",
                    ),
                ),
                slots = listOf(
                    ActionRecipeSlot(name = "recipient", example = "маме"),
                    ActionRecipeSlot(name = "text", example = "привет"),
                ),
                successCount = 3,
            ),
        )
        store.upsert(
            ActionRecipe(
                id = "other",
                title = "Другое",
                packageName = "com.other",
                intentKey = "напиши {recipient} {text}",
                enabled = true,
                steps = listOf(
                    ActionRecipeStep(ordinal = 0, actionType = "click", humanLabel = "x"),
                ),
                slots = listOf(
                    ActionRecipeSlot(name = "recipient"),
                    ActionRecipeSlot(name = "text"),
                ),
                successCount = 1,
            ),
        )

        val matcher = ActionRecipeMatcher(store)
        val match = matcher.findMatch(
            userQuery = "напиши папе пока",
            defaultApps = mapOf(
                DefaultAppCategory.MESSENGER to DefaultAppSelection(
                    packageName = "org.telegram.messenger",
                    appLabel = "Telegram",
                ),
            ),
        )
        assertNotNull(match)
        assertEquals("tg", match!!.recipe.id)
        assertEquals("папе", match.slots["recipient"])
        assertEquals("пока", match.slots["text"])
    }

    @Test
    fun findMatch_skipsDisabledAndIncompleteSlots() = runBlocking {
        val store = store()
        store.upsert(
            ActionRecipe(
                id = "off",
                title = "Off",
                packageName = "org.telegram.messenger",
                intentKey = "таймер {duration}",
                enabled = false,
                steps = listOf(ActionRecipeStep(0, "click", "x")),
                slots = listOf(ActionRecipeSlot(name = "duration")),
            ),
        )
        val matcher = ActionRecipeMatcher(store)
        assertNull(matcher.findMatch("таймер 5 минут"))
    }

    @Test
    fun intentKey_roundTrip() {
        val key = ActionSlotParameterizer.buildIntentKey(
            userQuery = "Напиши маме привет",
            slotValues = mapOf("recipient" to "маме", "text" to "привет"),
        )
        assertTrue(key.contains("{recipient}"))
        assertTrue(key.contains("{text}"))
        val slots = ActionSlotParameterizer.extractSlots(
            userQuery = "Напиши папе пока",
            intentKey = key,
            declared = listOf(
                ActionRecipeSlot(name = "recipient"),
                ActionRecipeSlot(name = "text"),
            ),
        )
        assertNotNull(slots)
        assertEquals("папе", slots!!["recipient"])
        assertEquals("пока", slots["text"])
    }
}
