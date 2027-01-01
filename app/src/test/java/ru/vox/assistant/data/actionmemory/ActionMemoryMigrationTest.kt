package ru.vox.assistant.data.actionmemory

import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ru.vox.assistant.data.ActionMemoryStore
import ru.vox.assistant.data.ActionNodeSelector
import ru.vox.assistant.data.ActionRecipe
import ru.vox.assistant.data.ActionRecipeStep

class ActionMemoryMigrationTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun migrate_disablesCorruptRecipientTimeAndLegacyToggle() {
        val corrupt = ActionRecipe(
            id = "bad-slot",
            title = "Будильник",
            intentKey = "поставь будильник на {recipient}:30",
            enabled = true,
            schemaVersion = 1,
            steps = listOf(
                ActionRecipeStep(ordinal = 0, actionType = "open_app", humanLabel = "Часы"),
            ),
        )
        val legacyToggle = ActionRecipe(
            id = "bad-toggle",
            title = "Отмени",
            intentKey = "отмени будильник на 16:30",
            enabled = true,
            schemaVersion = 1,
            steps = listOf(
                ActionRecipeStep(
                    ordinal = 0,
                    actionType = "click",
                    humanLabel = "Включено",
                    selector = ActionNodeSelector(
                        staticText = "Включено",
                        cls = "Switch",
                        clickable = true,
                        checkable = true,
                    ),
                    rowContext = null,
                ),
            ),
        )
        val safe = ActionRecipe(
            id = "ok",
            title = "Ок",
            intentKey = "открой настройки",
            enabled = true,
            schemaVersion = 1,
            steps = listOf(
                ActionRecipeStep(
                    ordinal = 0,
                    actionType = "click",
                    humanLabel = "Wi‑Fi",
                    selector = ActionNodeSelector(staticText = "Wi‑Fi", clickable = true),
                ),
            ),
        )
        val migrated = ActionMemoryMigration.migrate(listOf(corrupt, legacyToggle, safe))
        assertFalse(migrated.first { it.id == "bad-slot" }.enabled)
        assertFalse(migrated.first { it.id == "bad-toggle" }.enabled)
        assertTrue(migrated.first { it.id == "ok" }.enabled)
        assertEquals(
            ActionRecipe.CURRENT_SCHEMA_VERSION,
            migrated.first {
                it.id == "ok"
            }.schemaVersion,
        )
    }

    @Test
    fun storeLoad_persistsDisabledLegacyRecipes() {
        val file = File(tmp.root, ActionMemoryStore.FILE_NAME)
        file.writeText(
            """
            {
              "recipes": [
                {
                  "id": "legacy",
                  "title": "Старый",
                  "packageName": "com.android.deskclock",
                  "appLabel": "Часы",
                  "intentKey": "поставь будильник на {recipient}:30",
                  "enabled": true,
                  "schemaVersion": 1,
                  "steps": [
                    {
                      "ordinal": 0,
                      "actionType": "click",
                      "humanLabel": "Включено",
                      "selector": {
                        "staticText": "Включено",
                        "cls": "Switch",
                        "clickable": true,
                        "checkable": true
                      }
                    }
                  ],
                  "slots": [],
                  "successCount": 2,
                  "failCount": 0,
                  "appVersionCode": 1,
                  "createdAt": 1,
                  "updatedAt": 1
                }
              ]
            }
            """.trimIndent(),
        )
        val loaded = runBlocking { ActionMemoryStore(file).also { it.load() } }.findById("legacy")
        assertFalse(loaded!!.enabled)
        assertEquals(ActionRecipe.CURRENT_SCHEMA_VERSION, loaded.schemaVersion)

        val reloaded = runBlocking { ActionMemoryStore(file).also { it.load() } }.findById("legacy")
        assertFalse(reloaded!!.enabled)
        assertNull(
            ActionRecipeMatcher(
                runBlocking {
                    ActionMemoryStore(file).also { it.load() }
                },
            ).findMatch(
                "поставь будильник на 16:30",
            ),
        )
    }
}
