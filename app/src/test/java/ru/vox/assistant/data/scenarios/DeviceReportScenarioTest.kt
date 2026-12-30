package ru.vox.assistant.data.scenarios

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.assistant.data.mediacleanup.FakeMediaCleanupDevice
import ru.vox.feature.a11y.ScreenDistiller.DistilledNode

/** Regressions for the 0.28.0 device reports. */
class DeviceReportScenarioTest {

    private class Device(var screen: () -> List<DistilledNode>) : ScenarioDevice {
        var pkg: String? = null
        val pressed = mutableListOf<String>()
        val pasted = mutableListOf<String>()
        var setTextOk = true
        var evidence: List<DistilledNode> = emptyList()
        var url: String? = null
        var onClick: (DistilledNode) -> Unit = {}
        var onText: (String) -> Unit = {}
        override suspend fun launch(packageName: String) = true.also { pkg = packageName }
        override suspend fun read() = ScenarioScreen(pkg, if (pkg == null) emptyList() else screen())
        override suspend fun click(node: DistilledNode, packageName: String, selfOnly: Boolean): Boolean {
            pressed += node.text ?: node.desc ?: node.viewId.orEmpty()
            onClick(node)
            return true
        }
        override suspend fun longClick(node: DistilledNode, packageName: String) = false
        override suspend fun setText(node: DistilledNode, packageName: String, text: String): Boolean {
            if (!setTextOk && text.isNotEmpty()) return false
            onText(text)
            return true
        }
        override suspend fun pasteText(node: DistilledNode, packageName: String, text: String): Boolean {
            pasted += text
            onText(text)
            return true
        }
        override suspend fun pageEvidence(packageName: String) = evidence
        override suspend fun stepPicker(node: DistilledNode, packageName: String, forward: Boolean) = false
        override suspend fun scroll(packageName: String, down: Boolean) = false
        var onBack: () -> Unit = {}
        override suspend fun back() = true.also { onBack() }
        override suspend fun settle(ms: Long, ticking: Boolean) = Unit
        override suspend fun setAlarm(packageName: String, hour: Int, minute: Int, label: String) = false
        override suspend fun setTimer(packageName: String, seconds: Int, label: String) = false
        override suspend fun openUrl(packageName: String, url: String): Boolean {
            this.url = url
            return launch(packageName)
        }
        override fun nowMs() = 0L
        override fun localMinutes() = 600
    }

    private fun n(
        id: Int,
        text: String? = null,
        desc: String? = null,
        viewId: String? = null,
        cls: String? = null,
        clickable: Boolean = false,
        editable: Boolean = false,
        l: Int = 0,
        t: Int = 300,
        r: Int = 1200,
        b: Int = t + 200,
    ) = DistilledNode(
        id, text = text, desc = desc, viewId = viewId, cls = cls, clickable = clickable,
        editable = editable, left = l, top = t, right = r, bottom = b,
    )

    private fun item(id: String, pkg: String): ScenarioQueueBuilder.QueueItem {
        val def = BuiltinScenarioPacks.byId(id)!!
        return ScenarioQueueBuilder.QueueItem(Scenario(def, true), pkg, "App", def.categoryId)
    }

    private fun ctx() = ScenarioBatchSession.RunContext(ScenarioArtifactLedger(), { false }, true)

    @Test
    fun media_startsFromLibraryItemForEachReportedApp() = runTest {
        val cases = listOf(
            Triple("org.videolan.vlc", "local_music", "Аудио"),
            Triple("org.videolan.vlc", "local_video", "Видео"),
            Triple("ru.yandex.music", "streaming_music", "Главная"),
            Triple("com.google.android.youtube", "streaming_video", "Главная"),
        )
        for ((pkg, category, tab) in cases) {
            var mode = "empty"
            val device = Device {
                val nav = n(9, text = tab, clickable = true, t = 2400, r = 300, b = 2500)
                when (mode) {
                    "empty" -> listOf(n(1, text = "Пусто", t = 100), nav)
                    "list" -> listOf(n(1, text = "Первый элемент 3:45", clickable = true, t = 400), nav)
                    "playing" -> listOf(n(1, desc = "Пауза", clickable = true, t = 2000))
                    else -> listOf(n(1, desc = "Воспроизвести", clickable = true, t = 2000))
                }
            }
            device.onClick = { node ->
                mode = when (node.text ?: node.desc) {
                    tab -> "list"
                    "Первый элемент 3:45", "Воспроизвести" -> "playing"
                    "Пауза" -> "paused"
                    else -> mode
                }
            }
            val result = BuiltinScenarioExecutor(device, media = FakeMediaCleanupDevice(pkg))
                .execute(item("$category.play_pause_next", pkg), ctx())
            assertEquals("$pkg/$category: ${result.error}", ScenarioRunStatus.PASSED, result.status)
            assertEquals(listOf(tab, "Первый элемент 3:45", "Пауза"), device.pressed)
        }
    }

    @Test
    fun playControl_ignoresPlaylistAndDisplay() {
        assertNull(ScenarioScreenVerifiers.playControl(listOf(n(1, text = "Playlist", viewId = "display_mode"))))
        assertEquals(1, ScenarioScreenVerifiers.playControl(listOf(n(1, desc = "Слушать")))?.id)
        assertEquals(1, ScenarioScreenVerifiers.playControl(listOf(n(1, desc = "Перемешать")))?.id)
    }

    @Test
    fun notificationControls_recordsOnlyExecutedSteps() = runTest {
        val pkg = "ru.yandex.music"
        var playing = false
        val device = Device { listOf(n(1, desc = if (playing) "Пауза" else "Воспроизвести", clickable = true)) }
        device.onClick = { playing = it.desc == "Воспроизвести" }
        val result = BuiltinScenarioExecutor(device, media = FakeMediaCleanupDevice(pkg))
            .execute(item("streaming_music.notification_controls", pkg), ctx())
        val steps = result.steps.associate { it.stepId to it.status }
        assertEquals(ScenarioRunStatus.PASSED, steps["play"])
        assertEquals(ScenarioRunStatus.UNSUPPORTED, steps["shade"])
        for (id in listOf("pause", "play_notif", "pause_again")) {
            assertEquals(id, ScenarioRunStatus.SKIPPED, steps[id])
        }
    }

    @Test
    fun gmail_tapsSearchBarAndPastesWhenSetTextFails() = runTest {
        var mode = "inbox"
        var query = ""
        val device = Device {
            when (mode) {
                "inbox" -> listOf(
                    n(1, text = "Поиск в почте", viewId = "open_search_bar_text_view", editable = true, t = 100),
                    n(3, text = "Написать", clickable = true, t = 2200),
                )
                "search" -> listOf(
                    n(2, text = query.ifEmpty { "Поиск в почте" }, viewId = "open_search_view_edit_text", editable = true, t = 100),
                )
                else -> listOf(n(4, text = "Кому", editable = true, t = 300))
            }
        }
        device.setTextOk = false
        device.onClick = { mode = if (it.text == "Написать") "compose" else "search" }
        device.onText = { query = it }
        device.onBack = { mode = "inbox" }
        val result = BuiltinScenarioExecutor(device)
            .execute(item("mail.open_compose_nosend", "com.google.android.gm"), ctx())
        assertEquals(result.error, ScenarioRunStatus.PASSED, result.status)
        assertEquals("Поиск в почте", device.pressed.first())
        assertEquals(listOf("Vox"), device.pasted)
    }

    @Test
    fun yandexBrowser_verifiesGoogleViaOmniboxOrTitle() = runTest {
        val device = Device { listOf(n(1, desc = "Вкладки", clickable = true)) }
        device.evidence = listOf(n(1, text = "www.google.com", viewId = "bro_omnibox_collapsed_title"))
        val result = BuiltinScenarioExecutor(device)
            .execute(item("browser.open_and_read_title", "com.yandex.browser"), ctx())
        assertEquals(result.error, ScenarioRunStatus.PASSED, result.status)
        assertEquals("https://google.com", device.url)
        assertEquals("omnibox_domain", result.verifierDetail)

        assertTrue(ScenarioScreenVerifiers.verifyPageTitle(listOf(n(1, text = "Google", viewId = "window_title"))).passed)
        assertTrue(ScenarioScreenVerifiers.verifyPageTitle(listOf(n(1, text = "Google", cls = "WebView"))).passed)
        assertFalse(ScenarioScreenVerifiers.verifyPageTitle(listOf(n(1, text = "yandex.ru", viewId = "url_bar"))).passed)
    }

    @Test
    fun xiaomiStopwatch_findsUnlabeledRoundStart() {
        val nodes = listOf(
            n(1, text = "00:00.00", t = 500),
            n(2, cls = "ImageButton", viewId = "center_btn", clickable = true, l = 500, t = 1900, r = 700, b = 2100),
            n(3, text = "Секундомер", clickable = true, t = 2400, r = 300, b = 2500),
        )
        assertEquals(2, ScenarioScreenVerifiers.startControl(nodes)?.id)
    }

    @Test
    fun xiaomiTab_withStateSuffix() {
        val nodes = listOf(
            n(1, text = "Будильник", t = 100),
            n(2, text = "Будильник · выбрано", t = 2400, r = 300, b = 2500),
            n(3, text = "Таймер · не выбрано", l = 900, t = 2400, b = 2500),
        )
        val alarm = ScenarioScreenVerifiers.clockTab(nodes, ScenarioScreenVerifiers.ClockTab.ALARM)!!
        assertEquals(2, alarm.id)
        assertTrue(ScenarioScreenVerifiers.isTabSelected(alarm))
        val timer = ScenarioScreenVerifiers.clockTab(nodes, ScenarioScreenVerifiers.ClockTab.TIMER)!!
        assertFalse(ScenarioScreenVerifiers.isTabSelected(timer))
    }
}
