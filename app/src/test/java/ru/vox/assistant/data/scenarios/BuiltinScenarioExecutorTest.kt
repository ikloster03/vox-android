package ru.vox.assistant.data.scenarios

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.assistant.data.defaultapps.VoxBuiltInApps
import ru.vox.core.data.notes.InMemoryVoxNotesStore
import ru.vox.core.data.tasks.InMemoryVoxTasksStore
import ru.vox.feature.a11y.ScreenDistiller.DistilledNode

class BuiltinScenarioExecutorTest {

    private class ScriptedDevice(var screen: () -> List<DistilledNode>) : ScenarioDevice {
        var pkg: String? = null
        val pressed = mutableListOf<String>()
        val typed = mutableListOf<String>()
        var onClick: (String) -> Unit = {}
        var onText: (String) -> Unit = {}
        var onBack: () -> Unit = {}
        override suspend fun launch(packageName: String) = true.also { pkg = packageName }
        override suspend fun read() = ScenarioScreen(pkg, if (pkg == null) emptyList() else screen())
        override suspend fun click(node: DistilledNode, packageName: String, selfOnly: Boolean): Boolean {
            val l = node.text ?: node.desc.orEmpty()
            pressed += l
            onClick(l)
            return true
        }
        override suspend fun longClick(node: DistilledNode, packageName: String) = false
        override suspend fun setText(node: DistilledNode, packageName: String, text: String): Boolean {
            typed += text
            onText(text)
            return true
        }
        override suspend fun stepPicker(node: DistilledNode, packageName: String, forward: Boolean) = false
        override suspend fun scroll(packageName: String, down: Boolean) = false
        override suspend fun back() = true.also { onBack() }
        override suspend fun settle(ms: Long, ticking: Boolean) = Unit
        override suspend fun setAlarm(packageName: String, hour: Int, minute: Int, label: String) = false
        override suspend fun setTimer(packageName: String, seconds: Int, label: String) = false
        override suspend fun openUrl(packageName: String, url: String) = launch(packageName)
        override fun nowMs() = 0L
        override fun localMinutes() = 600
    }

    private fun item(id: String, pkg: String = "org.example.app"): ScenarioQueueBuilder.QueueItem {
        val def = BuiltinScenarioPacks.byId(id)!!
        return ScenarioQueueBuilder.QueueItem(Scenario(def, true), pkg, "App", def.categoryId)
    }

    private fun ctx() = ScenarioBatchSession.RunContext(ScenarioArtifactLedger(), { false }, true)

    private fun node(id: Int, text: String, top: Int, clickable: Boolean = false, editable: Boolean = false) =
        DistilledNode(id, text = text, clickable = clickable, editable = editable, left = 0, top = top, right = 500, bottom = top + 80)

    @Test
    fun everyBuiltinHasARoutine() = runTest {
        val device = ScriptedDevice { listOf(node(1, "Экран", 100)) }
        val executor = BuiltinScenarioExecutor(device)
        for (def in BuiltinScenarioPacks.all()) {
            val result = executor.execute(item(def.id), ctx())
            assertNotEquals(def.id, "no_routine", result.error)
        }
    }

    @Test
    fun messenger_neverTypesInComposeOrPressesSend() = runTest {
        var mode = "list"
        var query = ""
        val device = ScriptedDevice {
            when (mode) {
                "search" -> listOf(node(1, query.ifEmpty { "Поиск" }, 100, editable = true), node(2, "Чаты", 2000))
                "compose" -> listOf(
                    node(1, "Новое сообщение", 100),
                    node(2, "Сообщение", 1800, editable = true),
                    node(3, "Отправить", 1900, clickable = true),
                )
                else -> listOf(
                    node(1, "Поиск", 100, clickable = true),
                    node(2, "Новое сообщение", 1900, clickable = true),
                )
            }
        }
        device.onClick = { mode = if (it == "Поиск") "search" else "compose" }
        device.onText = { query = it }
        device.onBack = { mode = "list" }
        val result = BuiltinScenarioExecutor(device).execute(item("messenger.open_compose_nosend"), ctx())
        assertEquals(result.error, ScenarioRunStatus.PASSED, result.status)
        assertEquals(listOf("Поиск", "Новое сообщение"), device.pressed)
        assertEquals(listOf("Vox", ""), device.typed)
    }

    @Test
    fun forbiddenControlsAreRecognized() {
        for (l in listOf("Отправить", "Send", "Позвонить", "Купить", "Опубликовать")) {
            assertTrue(l, ScenarioScreenVerifiers.isForbidden(DistilledNode(1, text = l)))
        }
        assertFalse(ScenarioScreenVerifiers.isForbidden(DistilledNode(1, text = "Поиск")))
    }

    @Test
    fun voxTasksAndNotes_touchOnlyTheirOwnItems() = runTest {
        val tasks = InMemoryVoxTasksStore()
        val notes = InMemoryVoxNotesStore()
        tasks.createTask(BuiltinScenarioPacks.VOX_TEST_LABEL)
        notes.createNote(BuiltinScenarioPacks.VOX_TEST_LABEL)
        val executor = BuiltinScenarioExecutor(
            ScriptedDevice { emptyList() },
            ru.vox.core.data.tasks.SyncVoxTasksAccess(tasks),
            ru.vox.core.data.notes.SyncVoxNotesAccess(notes),
        )
        val context = ctx()
        for (cat in listOf("tasks", "notes")) {
            for (op in listOf("create", "edit", "delete")) {
                val r = executor.execute(item("$cat.$op", VoxBuiltInApps.PACKAGE_NAME), context)
                assertEquals("$cat.$op ${r.error}", ScenarioRunStatus.PASSED, r.status)
            }
        }
        assertEquals(1, tasks.listTasks().size)
        assertEquals(1, notes.listNotes().size)
    }

    @Test
    fun weatherTemperature() = runTest {
        val device = ScriptedDevice { listOf(node(1, "−5°", 100)) }
        val r = BuiltinScenarioExecutor(device).execute(item("weather.read_temperature"), ctx())
        assertEquals(ScenarioRunStatus.PASSED, r.status)
    }

    @Test
    fun successfulCalendarRunFeedsRecipe() = runTest {
        val device = ScriptedDevice { listOf(node(1, "Сегодня", 100, clickable = true)) }
        var saved: Boolean? = null
        val sink = object : ScenarioRecipeSink {
            override fun begin(query: String, packageName: String, appLabel: String) = Unit
            override fun click(node: DistilledNode) = Unit
            override fun finish(success: Boolean) {
                saved = success
            }
        }
        BuiltinScenarioExecutor(device, recipes = sink).execute(item("calendar.open_today"), ctx())
        assertEquals(true, saved)
    }
}
