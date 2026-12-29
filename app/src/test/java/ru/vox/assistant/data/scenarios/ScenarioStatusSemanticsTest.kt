package ru.vox.assistant.data.scenarios

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.assistant.data.mediacleanup.FakeMediaCleanupDevice
import ru.vox.assistant.data.mediacleanup.MediaShadeFixtures
import ru.vox.feature.a11y.ScreenDistiller.DistilledNode

class ScenarioStatusSemanticsTest {

    @Test
    fun verifyPageTitle_acceptsGoogle() {
        val nodes = listOf(
            DistilledNode(
                id = 1,
                text = "https://google.com",
                viewId = "url_bar",
                editable = true,
                packageName = "com.yandex.browser",
            ),
        )
        assertTrue(ScenarioScreenVerifiers.verifyPageTitle(nodes).passed)
    }

    @Test
    fun clockTab_prefersBottomTab_overSlidingButton() {
        val nodes = listOf(
            DistilledNode(
                id = 1,
                text = "Включено",
                desc = "Будильник",
                cls = "SlidingButton",
                clickable = true,
                checked = true,
                packageName = "com.android.deskclock",
                left = 980,
                top = 400,
                right = 1130,
                bottom = 500,
                row = "12:00, Однократно",
            ),
            DistilledNode(
                id = 2,
                text = "Будильник",
                clickable = true,
                selected = true,
                packageName = "com.android.deskclock",
                left = 0,
                top = 2500,
                right = 300,
                bottom = 2600,
            ),
        )
        val tab = ScenarioScreenVerifiers.clockTab(nodes, ScenarioScreenVerifiers.ClockTab.ALARM)
        assertEquals(2, tab?.id)
    }

    @Test
    fun playPauseNext_optionalNext_isPassed() = runTest {
        val media = FakeMediaCleanupDevice(MediaShadeFixtures.YA_MUSIC)
        val device = object : ScenarioDevice {
            var playing = false
            var fg: String? = null
            override suspend fun launch(packageName: String): Boolean {
                fg = packageName
                return true
            }
            override suspend fun read(): ScenarioScreen {
                val nodes = buildList {
                    add(
                        DistilledNode(
                            id = 1,
                            desc = if (playing) "Пауза" else "Воспроизвести",
                            clickable = true,
                            packageName = MediaShadeFixtures.YA_MUSIC,
                        ),
                    )
                }
                return ScenarioScreen(fg, nodes)
            }
            override suspend fun click(node: DistilledNode, packageName: String, selfOnly: Boolean): Boolean {
                when {
                    node.desc.equals("Воспроизвести", true) -> playing = true
                    node.desc.equals("Пауза", true) -> playing = false
                }
                return true
            }
            override suspend fun longClick(node: DistilledNode, packageName: String) = false
            override suspend fun setText(node: DistilledNode, packageName: String, text: String) = false
            override suspend fun stepPicker(node: DistilledNode, packageName: String, forward: Boolean) = false
            override suspend fun scroll(packageName: String, down: Boolean) = false
            override suspend fun back() = true
            override suspend fun settle(ms: Long, ticking: Boolean) = Unit
            override suspend fun setAlarm(packageName: String, hour: Int, minute: Int, label: String) = false
            override suspend fun setTimer(packageName: String, seconds: Int, label: String) = false
            override suspend fun openUrl(packageName: String, url: String) = false
            override fun nowMs() = 1L
            override fun localMinutes() = 600
        }
        val def = BuiltinScenarioPacks.byId("streaming_music.play_pause_next")
            ?: error("missing streaming_music.play_pause_next")
        val item = ScenarioQueueBuilder.QueueItem(
            Scenario(def, true),
            MediaShadeFixtures.YA_MUSIC,
            "Ya.Music",
            def.categoryId,
        )
        val result = BuiltinScenarioExecutor(device, media = media).execute(
            item,
            ScenarioBatchSession.RunContext(ScenarioArtifactLedger(), { false }, true),
        )
        assertEquals(ScenarioRunStatus.PASSED, result.status)
        val next = result.steps.firstOrNull { it.stepId == "next" }
        assertEquals(ScenarioRunStatus.UNSUPPORTED, next?.status)
    }

    @Test
    fun testUrl_isGoogle() {
        assertEquals("https://google.com", BuiltinScenarioExecutor.TEST_URL)
    }
}
