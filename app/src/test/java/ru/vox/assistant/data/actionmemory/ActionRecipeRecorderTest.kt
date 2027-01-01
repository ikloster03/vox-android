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
import ru.vox.feature.a11y.ScreenDistiller

class ActionRecipeRecorderTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun store() = ActionMemoryStore(File(tmp.root, "action_memory.json"))

    @Test
    fun commit_savesStableSelectorsAndSlots() = runBlocking {
        val store = store()
        val recorder = ActionRecipeRecorder(store)
        recorder.begin("напиши маме привет в телеграме")
        recorder.onOpenApp(
            packageName = "org.telegram.messenger",
            appLabel = "Telegram",
            appVersionCode = 42L,
            success = true,
        )
        recorder.onUiAction(
            action = "click",
            node = ScreenDistiller.DistilledNode(
                id = 7,
                text = "Мама",
                desc = "Мама",
                cls = "TextView",
                viewId = "chat_title",
                clickable = true,
                packageName = "org.telegram.messenger",
                left = 10,
                top = 20,
                right = 200,
                bottom = 80,
            ),
            textArg = null,
            success = true,
        )
        recorder.onUiAction(
            action = "set_text",
            node = ScreenDistiller.DistilledNode(
                id = 9,
                text = null,
                desc = "Сообщение",
                cls = "EditText",
                viewId = "message",
                editable = true,
                packageName = "org.telegram.messenger",
                left = 10,
                top = 900,
                right = 900,
                bottom = 1000,
            ),
            textArg = "привет",
            success = true,
        )

        val saved = runBlocking { recorder.commitIfSuccessful(turnSuccess = true) }
        assertNotNull(saved)
        assertEquals(3, saved!!.steps.size)
        assertEquals("open_app", saved.steps[0].actionType)
        assertEquals("click", saved.steps[1].actionType)
        assertEquals("chat_title", saved.steps[1].selector.viewId)
        assertEquals("Мама", saved.steps[1].selector.staticText)
        assertEquals("set_text", saved.steps[2].actionType)
        assertEquals("text", saved.steps[2].slotName)
        assertNull(saved.steps[2].selector.staticText)
        assertTrue(saved.intentKey.contains("{text}"))
        assertEquals(42L, saved.appVersionCode)
        assertEquals(1, saved.successCount)
        assertEquals("chat_title", saved.steps[1].selector.viewId)
        // Ephemeral distilled id must not leak into selector fields.
        assertTrue(saved.steps.none { it.humanLabel.contains("id=7") })
    }

    @Test
    fun commit_skipsDestructiveAndInterrupted() = runBlocking {
        val store = store()
        val recorder = ActionRecipeRecorder(store)
        recorder.begin("удали чат с мамой")
        recorder.onOpenApp("org.telegram.messenger", "Telegram", 1L, true)
        assertNull(runBlocking { recorder.commitIfSuccessful(true) })

        recorder.begin("напиши привет")
        recorder.onOpenApp("org.telegram.messenger", "Telegram", 1L, true)
        recorder.markInterrupted()
        assertNull(runBlocking { recorder.commitIfSuccessful(true) })

        recorder.begin("напиши привет")
        recorder.onUiAction("click", node = null, textArg = null, success = true)
        assertNull(runBlocking { recorder.commitIfSuccessful(turnSuccess = false) })
        assertTrue(store.list().isEmpty())
    }

    @Test
    fun click_storesRowContextForAlarmToggle() = runBlocking {
        val store = store()
        val recorder = ActionRecipeRecorder(store)
        recorder.begin("Отмени будильник на 16:30")
        recorder.onOpenApp("com.android.deskclock", "Часы", 1L, true)
        recorder.onUiAction(
            action = "click",
            node = ScreenDistiller.DistilledNode(
                id = 6,
                desc = "Будильник",
                cls = "SlidingButton",
                clickable = true,
                checked = true,
                packageName = "com.android.deskclock",
                left = 981,
                top = 1501,
                right = 1133,
                bottom = 1600,
                row = "16:30, Однократно",
            ),
            textArg = null,
            success = true,
        )
        val saved = runBlocking { recorder.commitIfSuccessful(true) }
        assertNotNull(saved)
        assertEquals("{time}, Однократно", saved!!.steps.last().rowContext)
        assertEquals(true, saved.steps.last().selector.checkable)
    }

    @Test
    fun unsafeHealAfterNavigateBack_skipsHeal() = runBlocking {
        val store = store()
        store.upsert(
            ActionRecipe(
                id = "heal-me",
                title = "Отмени",
                packageName = "com.android.deskclock",
                intentKey = "отмени будильник на 16:30",
                enabled = true,
                successCount = 1,
                failCount = 1,
            ),
        )
        val recorder = ActionRecipeRecorder(store)
        recorder.begin(
            userQuery = "Отмени будильник на 16:30",
            healRecipeId = "heal-me",
            healingAfterReplayFailure = true,
        )
        recorder.onUiAction(
            action = "navigate_back",
            node = null,
            textArg = null,
            success = true,
        )
        recorder.onUiAction(
            action = "click",
            node = ScreenDistiller.DistilledNode(
                id = 6,
                desc = "Будильник",
                cls = "SlidingButton",
                clickable = true,
                checked = true,
                packageName = "com.android.deskclock",
                left = 981,
                top = 1501,
                right = 1133,
                bottom = 1600,
                row = "16:30, Однократно",
            ),
            textArg = null,
            success = true,
        )
        assertNull(runBlocking { recorder.commitIfSuccessful(true) })
        assertEquals(1, store.findById("heal-me")!!.successCount)
        assertEquals(1, store.findById("heal-me")!!.failCount)
    }

    @Test
    fun staticText_omitsTypedAndLongDynamicContent() {
        assertNull(
            ActionNodeSelectorFactory.sanitizeStaticText("привет", typedText = "привет"),
        )
        assertNull(
            ActionNodeSelectorFactory.sanitizeStaticText(
                "это очень длинное динамическое сообщение из чата с кучей слов подряд",
                typedText = "",
            ),
        )
        assertEquals("Отправить", ActionNodeSelectorFactory.sanitizeStaticText("Отправить", ""))
    }
}
