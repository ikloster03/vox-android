package ru.vox.assistant.data.actionmemory

import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ru.vox.assistant.data.ActionMemoryStore
import ru.vox.assistant.data.ActionNodeSelector
import ru.vox.assistant.data.ActionRecipe
import ru.vox.assistant.data.ActionRecipeSlot
import ru.vox.assistant.data.ActionRecipeStep
import ru.vox.feature.a11y.ScreenDistiller

class ActionRecipeReplayerTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun store() = ActionMemoryStore(File(tmp.root, "action_memory.json"))

    private class FakeDevice(
        var nodes: List<ScreenDistiller.DistilledNode> = emptyList(),
        var pkg: String? = "org.telegram.messenger",
        var version: Long = 10L,
        var running: Boolean = true,
    ) : ActionRecipeDeviceGateway {
        val opened = mutableListOf<String>()
        val clicks = mutableListOf<Int>()
        val texts = mutableListOf<Pair<Int, String>>()
        var llmCalls = 0

        override suspend fun openApp(packageName: String): Boolean {
            opened += packageName
            return true
        }

        override suspend fun awaitScreenReady() = Unit

        override fun currentNodes() = nodes

        override fun currentPackage() = pkg

        override fun appVersionCode(packageName: String) = version

        override fun performClick(
            nodeId: Int,
            left: Int?,
            top: Int?,
            right: Int?,
            bottom: Int?,
        ): Boolean {
            clicks += nodeId
            nodes = nodes.map { n ->
                if (n.id == nodeId && n.checked != null) n.copy(checked = !n.checked!!) else n
            }
            return true
        }

        override fun performSetText(nodeId: Int, text: String): Boolean {
            texts += nodeId to text
            return true
        }

        override fun performScroll(nodeId: Int): Boolean = true

        override fun performBack(): Boolean = true

        override fun noteStep(type: String, humanLabel: String) = Unit

        override fun isExecutionActive(): Boolean = running
    }

    private fun sampleRecipe(
        id: String = "r1",
        failCount: Int = 0,
        enabled: Boolean = true,
        version: Long = 10L,
    ) = ActionRecipe(
        id = id,
        title = "Написать",
        packageName = "org.telegram.messenger",
        appLabel = "Telegram",
        intentKey = "напиши {text}",
        enabled = enabled,
        failCount = failCount,
        successCount = 1,
        appVersionCode = version,
        slots = listOf(ActionRecipeSlot(name = "text", example = "привет")),
        steps = listOf(
            ActionRecipeStep(
                ordinal = 0,
                actionType = "open_app",
                humanLabel = "Telegram",
                argValue = "org.telegram.messenger",
            ),
            ActionRecipeStep(
                ordinal = 1,
                actionType = "set_text",
                humanLabel = "Текст",
                selector = ActionNodeSelector(
                    packageName = "org.telegram.messenger",
                    viewId = "message",
                    cls = "EditText",
                    editable = true,
                    bounds = "10,900,900,1000",
                ),
                slotName = "text",
            ),
        ),
    )

    @Test
    fun replay_succeedsWithoutBlindClick_andRecordsSuccess() = runBlocking {
        val store = store()
        store.upsert(sampleRecipe())
        // Unique open-chat header required before Telegram set_text (recipient gate).
        val device = FakeDevice(
            nodes = listOf(
                ScreenDistiller.DistilledNode(
                    id = 1,
                    text = "Избранное",
                    editable = false,
                    packageName = "org.telegram.messenger",
                    top = 40,
                    bottom = 100,
                ),
                ScreenDistiller.DistilledNode(
                    id = 5,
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
            ),
        )
        val replayer = ActionRecipeReplayer(device, store)
        val outcome = replayer.replay(
            recipe = store.findById("r1")!!,
            slotValues = mapOf("text" to "пока"),
            expectedTelegramChatQueries = listOf("Избранное", "Saved Messages"),
        )
        assertTrue(outcome is ActionRecipeReplayer.Outcome.Success)
        assertEquals(listOf("org.telegram.messenger"), device.opened)
        assertEquals(listOf(5 to "пока"), device.texts)
        assertEquals(2, store.findById("r1")!!.successCount)
        assertEquals(0, store.findById("r1")!!.failCount)
        assertEquals(0, device.llmCalls)
    }

    @Test
    fun replay_visibleHeaderDoesNotAuthorizeUnknownRecipient() = runBlocking {
        val store = store()
        val recipe = sampleRecipe(failCount = 0)
        store.upsert(recipe)
        val device = FakeDevice(
            nodes = listOf(
                ScreenDistiller.DistilledNode(id = 1, text = "Папа", top = 40),
                ScreenDistiller.DistilledNode(
                    id = 5, desc = "Сообщение", cls = "EditText", viewId = "message", editable = true,
                    packageName = recipe.packageName, left = 10, top = 900, right = 900, bottom = 1000,
                ),
            ),
        )
        val result = ActionRecipeReplayer(device, store).replay(recipe, mapOf("text" to "пока"))
        assertTrue(result is ActionRecipeReplayer.Outcome.Fallback)
        assertEquals("telegram_recipient_unverified", (result as ActionRecipeReplayer.Outcome.Fallback).reason)
        assertTrue(device.texts.isEmpty())
        assertTrue(device.clicks.isEmpty())
    }

    @Test
    fun replay_sendClickWithVisibleButUnspecifiedRecipient_fallsBackBeforeClick() = runBlocking {
        val store = store()
        val recipe = sampleRecipe().copy(
            steps = listOf(
                ActionRecipeStep(
                    ordinal = 0,
                    actionType = "click",
                    humanLabel = "Send",
                    selector = ActionNodeSelector(viewId = "btn_send", desc = "Send", clickable = true),
                ),
            ),
        )
        store.upsert(recipe)
        val device = FakeDevice(
            nodes = listOf(
                ScreenDistiller.DistilledNode(id = 1, text = "Папа", top = 40),
                ScreenDistiller.DistilledNode(id = 2, desc = "Message", editable = true, top = 900),
                ScreenDistiller.DistilledNode(id = 3, desc = "Send", viewId = "btn_send", clickable = true),
            ),
        )
        val result = ActionRecipeReplayer(device, store).replay(recipe, emptyMap())
        assertTrue(result is ActionRecipeReplayer.Outcome.Fallback)
        assertEquals("telegram_recipient_unverified", (result as ActionRecipeReplayer.Outcome.Fallback).reason)
        assertTrue(device.clicks.isEmpty())
    }

    @Test
    fun replay_telegramSetTextWithoutUniqueRecipient_fallsBack() = runBlocking {
        val store = store()
        store.upsert(sampleRecipe(failCount = 0))
        val device = FakeDevice(
            nodes = listOf(
                ScreenDistiller.DistilledNode(
                    id = 5,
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
            ),
        )
        val replayer = ActionRecipeReplayer(device, store)
        val outcome = replayer.replay(
            recipe = store.findById("r1")!!,
            slotValues = mapOf("text" to "пока"),
            expectedTelegramChatQueries = listOf("Мама"),
        )
        assertTrue(outcome is ActionRecipeReplayer.Outcome.Fallback)
        val fallback = outcome as ActionRecipeReplayer.Outcome.Fallback
        assertEquals("telegram_recipient_unverified", fallback.reason)
        assertTrue(device.texts.isEmpty())
    }

    @Test
    fun replay_nodeMiss_fallsBackAndIncrementsFailCount() = runBlocking {
        val store = store()
        store.upsert(sampleRecipe(failCount = 0))
        val device = FakeDevice(nodes = emptyList())
        val replayer = ActionRecipeReplayer(device, store)
        val outcome = replayer.replay(
            recipe = store.findById("r1")!!,
            slotValues = mapOf("text" to "пока"),
        )
        assertTrue(outcome is ActionRecipeReplayer.Outcome.Fallback)
        val fallback = outcome as ActionRecipeReplayer.Outcome.Fallback
        assertEquals("node_not_found", fallback.reason)
        assertEquals(1, fallback.completedSteps.size) // open_app done
        assertEquals(1, store.findById("r1")!!.failCount)
        assertTrue(store.findById("r1")!!.enabled)
        val prompt = ActionRecipeFallbackPrompt.build(
            originalQuery = "напиши пока",
            recipe = fallback.recipe,
            completedSteps = fallback.completedSteps,
            reason = fallback.reason,
        )
        assertTrue(prompt.contains("напиши пока"))
        assertTrue(prompt.contains("ActionMemory fallback"))
        assertTrue(prompt.contains("Уже выполнено"))
    }

    @Test
    fun replay_unexpectedPackage_fallsBackWithoutClick() = runBlocking {
        val store = store()
        store.upsert(sampleRecipe())
        val device = FakeDevice(
            pkg = "com.android.systemui",
            nodes = listOf(
                ScreenDistiller.DistilledNode(
                    id = 5,
                    viewId = "message",
                    cls = "EditText",
                    editable = true,
                    packageName = "com.android.systemui",
                    left = 10,
                    top = 900,
                    right = 900,
                    bottom = 1000,
                ),
            ),
        )
        val outcome = ActionRecipeReplayer(device, store).replay(
            recipe = store.findById("r1")!!,
            slotValues = mapOf("text" to "x"),
        )
        assertTrue(outcome is ActionRecipeReplayer.Outcome.Fallback)
        assertTrue((outcome as ActionRecipeReplayer.Outcome.Fallback).reason.startsWith("unexpected_package"))
        assertTrue(device.texts.isEmpty())
        assertTrue(device.clicks.isEmpty())
    }

    @Test
    fun replay_ambiguousToggleWithoutRow_abortsBeforeAnyClick() = runBlocking {
        val store = store()
        store.upsert(
            ActionRecipe(
                id = "alarm",
                title = "Отмени",
                packageName = "com.android.deskclock",
                intentKey = "отмени будильник на 16:30",
                enabled = true,
                appVersionCode = 1L,
                steps = listOf(
                    ActionRecipeStep(
                        ordinal = 0,
                        actionType = "click",
                        humanLabel = "Включено",
                        selector = ActionNodeSelector(
                            desc = "Будильник",
                            cls = "SlidingButton",
                            clickable = true,
                            checkable = true,
                            bounds = "981,1501,1133,1600",
                        ),
                        rowContext = null,
                    ),
                ),
            ),
        )
        val device = FakeDevice(
            pkg = "com.android.deskclock",
            version = 1L,
            nodes = listOf(
                ScreenDistiller.DistilledNode(
                    id = 3,
                    desc = "Будильник",
                    cls = "SlidingButton",
                    clickable = true,
                    checked = true,
                    left = 981,
                    top = 1321,
                    right = 1133,
                    bottom = 1420,
                    row = "12:00, По будням | мит",
                    packageName = "com.android.deskclock",
                ),
                ScreenDistiller.DistilledNode(
                    id = 6,
                    desc = "Будильник",
                    cls = "SlidingButton",
                    clickable = true,
                    checked = true,
                    left = 981,
                    top = 1501,
                    right = 1133,
                    bottom = 1600,
                    row = "16:30, Однократно",
                    packageName = "com.android.deskclock",
                ),
            ),
        )
        val outcome = ActionRecipeReplayer(device, store).replay(
            recipe = store.findById("alarm")!!,
            slotValues = emptyMap(),
            userQueryHint = "отмени будильник",
        )
        assertTrue(outcome is ActionRecipeReplayer.Outcome.Fallback)
        assertEquals(
            "ambiguous_list_click_missing_row",
            (outcome as ActionRecipeReplayer.Outcome.Fallback).reason,
        )
        assertTrue(device.clicks.isEmpty())
    }

    @Test
    fun replay_rowContextUniquelyMatches1630() = runBlocking {
        val store = store()
        store.upsert(
            ActionRecipe(
                id = "alarm",
                title = "Отмени",
                packageName = "com.android.deskclock",
                intentKey = "отмени будильник на {time}",
                enabled = true,
                appVersionCode = 1L,
                slots = listOf(ActionRecipeSlot(name = "time", example = "16:30")),
                steps = listOf(
                    ActionRecipeStep(
                        ordinal = 0,
                        actionType = "click",
                        humanLabel = "Будильник",
                        selector = ActionNodeSelector(
                            desc = "Будильник",
                            cls = "SlidingButton",
                            clickable = true,
                            checkable = true,
                            bounds = "981,1501,1133,1600",
                        ),
                        rowContext = "{time}",
                    ),
                ),
            ),
        )
        val device = FakeDevice(
            pkg = "com.android.deskclock",
            version = 1L,
            nodes = listOf(
                ScreenDistiller.DistilledNode(
                    id = 3,
                    desc = "Будильник",
                    cls = "SlidingButton",
                    clickable = true,
                    checked = true,
                    left = 981,
                    top = 1321,
                    right = 1133,
                    bottom = 1420,
                    row = "12:00, По будням | мит",
                    packageName = "com.android.deskclock",
                ),
                ScreenDistiller.DistilledNode(
                    id = 6,
                    desc = "Будильник",
                    cls = "SlidingButton",
                    clickable = true,
                    checked = true,
                    left = 981,
                    top = 1501,
                    right = 1133,
                    bottom = 1600,
                    row = "16:30, Однократно",
                    packageName = "com.android.deskclock",
                ),
            ),
        )
        val outcome = ActionRecipeReplayer(device, store).replay(
            recipe = store.findById("alarm")!!,
            slotValues = mapOf("time" to "16:30"),
            userQueryHint = "Отмени будильник на 16:30",
        )
        assertTrue(outcome is ActionRecipeReplayer.Outcome.Success)
        assertEquals(listOf(6), device.clicks)

        // Replaying again must not flip the already-off alarm back on.
        val again = ActionRecipeReplayer(device, store).replay(
            recipe = store.findById("alarm")!!,
            slotValues = mapOf("time" to "16:30"),
            userQueryHint = "Отмени будильник на 16:30",
        )
        assertTrue(again is ActionRecipeReplayer.Outcome.Success)
        assertEquals(listOf(6), device.clicks)

        val base = store.findById("alarm")!!
        val setToggle = base.copy(
            id = "toggle",
            steps = listOf(base.steps.single().copy(actionType = "set_toggle", argValue = "true")),
        )
        store.upsert(setToggle)
        repeat(2) {
            val result = ActionRecipeReplayer(device, store).replay(
                recipe = store.findById("toggle")!!,
                slotValues = mapOf("time" to "16:30"),
                userQueryHint = "Включи будильник на 16:30",
            )
            assertTrue(result is ActionRecipeReplayer.Outcome.Success)
        }
        assertEquals(listOf(6, 6), device.clicks)
    }

    @Test
    fun threeFailures_disableRecipe_andHealRestores() = runBlocking {
        val store = store()
        store.upsert(sampleRecipe(failCount = 2))
        val device = FakeDevice(nodes = emptyList())
        val replayer = ActionRecipeReplayer(device, store)
        val outcome = replayer.replay(
            recipe = store.findById("r1")!!,
            slotValues = mapOf("text" to "x"),
        )
        assertTrue(outcome is ActionRecipeReplayer.Outcome.Fallback)
        assertFalse(store.findById("r1")!!.enabled)
        assertEquals(3, store.findById("r1")!!.failCount)

        val healed = store.heal(
            id = "r1",
            steps = listOf(
                ActionRecipeStep(
                    ordinal = 0,
                    actionType = "set_text",
                    humanLabel = "Текст",
                    selector = ActionNodeSelector(viewId = "input", editable = true),
                    slotName = "text",
                ),
            ),
            slots = listOf(ActionRecipeSlot(name = "text")),
            intentKey = "напиши {text}",
            packageName = "org.telegram.messenger",
            appLabel = "Telegram",
            appVersionCode = 11L,
        )!!
        assertTrue(healed.enabled)
        assertEquals(0, healed.failCount)
        assertEquals(11L, healed.appVersionCode)
        assertEquals("input", healed.steps.single().selector.viewId)
    }
}
