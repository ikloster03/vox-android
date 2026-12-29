package ru.vox.assistant.data.mediacleanup

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.assistant.data.scenarios.BuiltinScenarioExecutor
import ru.vox.assistant.data.scenarios.BuiltinScenarioPacks
import ru.vox.assistant.data.scenarios.Scenario
import ru.vox.assistant.data.scenarios.ScenarioBatchSession
import ru.vox.assistant.data.scenarios.ScenarioDevice
import ru.vox.assistant.data.scenarios.ScenarioQueueBuilder
import ru.vox.assistant.data.scenarios.ScenarioRunStatus
import ru.vox.assistant.data.scenarios.ScenarioScreen
import ru.vox.feature.a11y.ScreenDistiller.DistilledNode

class MediaNotificationScenarioTest {

    private open class FakePlayerDevice(
        val pkg: String,
        private val media: FakeMediaCleanupDevice,
    ) : ScenarioDevice {
        var playing = false
        var foreground: String? = null

        override suspend fun launch(packageName: String): Boolean {
            foreground = packageName
            media.foreground = packageName
            return true
        }

        override suspend fun read(): ScenarioScreen =
            ScenarioScreen(foreground, if (foreground == pkg) appNodes() else emptyList())

        override suspend fun click(node: DistilledNode, packageName: String, selfOnly: Boolean): Boolean {
            when {
                node.desc.equals("Play", true) || node.text.equals("Play", true) ||
                    node.desc.equals("Воспроизвести", true) -> {
                    playing = true
                    media.musicActive = true
                    if (media.sessions.none { it.id.packageName == pkg }) {
                        media.addPlayingSession(pkg)
                    } else {
                        media.sessions.replaceAll {
                            if (it.id.packageName == pkg) it.copy(playing = true) else it
                        }
                    }
                    media.shade = shadeFor(playing = true)
                }
                node.desc.equals("Pause", true) || node.text.equals("Pause", true) ||
                    node.desc.equals("Пауза", true) -> {
                    playing = false
                    media.musicActive = false
                    media.sessions.replaceAll {
                        if (it.id.packageName == pkg) it.copy(playing = false) else it
                    }
                    media.shade = shadeFor(playing = false)
                }
                node.desc.equals("Next", true) -> Unit
            }
            return true
        }

        override suspend fun longClick(node: DistilledNode, packageName: String) = false
        override suspend fun setText(node: DistilledNode, packageName: String, text: String) = false
        override suspend fun stepPicker(node: DistilledNode, packageName: String, forward: Boolean) = false
        override suspend fun scroll(packageName: String, down: Boolean) = false
        override suspend fun back(): Boolean {
            media.back()
            return true
        }
        override suspend fun settle(ms: Long, ticking: Boolean) = Unit
        override suspend fun setAlarm(packageName: String, hour: Int, minute: Int, label: String) = false
        override suspend fun setTimer(packageName: String, seconds: Int, label: String) = false
        override suspend fun openUrl(packageName: String, url: String) = false
        override fun nowMs(): Long = 1_700_000_000_000L
        override fun localMinutes(): Int = 10 * 60

        private fun appNodes(): List<DistilledNode> = listOf(
            MediaShadeFixtures.node(
                1,
                pkg,
                text = if (playing) "Now playing" else "Library",
            ),
            MediaShadeFixtures.node(
                2,
                pkg,
                desc = if (playing) "Pause" else "Play",
                viewId = if (playing) "pause" else "play",
            ),
            MediaShadeFixtures.node(3, pkg, desc = "Next", viewId = "next"),
        )

        private fun shadeFor(playing: Boolean): List<DistilledNode> = when (pkg) {
            MediaShadeFixtures.YOUTUBE -> MediaShadeFixtures.youtubeShade(playing)
            MediaShadeFixtures.VLC -> MediaShadeFixtures.vlcShade(playing)
            MediaShadeFixtures.YA_MUSIC -> MediaShadeFixtures.yaMusicShade(playing)
            MediaShadeFixtures.AUDIOBOOK -> MediaShadeFixtures.audiobookShade(playing)
            else -> MediaShadeFixtures.unknownAppVideoShade(playing)
        }
    }

    @Test
    fun notificationControls_passesForEachFixturePlayer() = runTest {
        val players = listOf(
            MediaShadeFixtures.YOUTUBE to "streaming_video",
            MediaShadeFixtures.VLC to "local_video",
            MediaShadeFixtures.YA_MUSIC to "streaming_music",
            MediaShadeFixtures.AUDIOBOOK to "audiobooks",
            MediaShadeFixtures.UNKNOWN_VIDEO to "local_video",
        )
        for ((pkg, category) in players) {
            val media = FakeMediaCleanupDevice(pkg)
            media.shade = when (pkg) {
                MediaShadeFixtures.YOUTUBE -> MediaShadeFixtures.youtubeShade(true)
                MediaShadeFixtures.VLC -> MediaShadeFixtures.vlcShade(true)
                MediaShadeFixtures.YA_MUSIC -> MediaShadeFixtures.yaMusicShade(true)
                MediaShadeFixtures.AUDIOBOOK -> MediaShadeFixtures.audiobookShade(true)
                else -> MediaShadeFixtures.unknownAppVideoShade(true)
            }
            val device = FakePlayerDevice(pkg, media)
            val executor = BuiltinScenarioExecutor(device = device, media = media)
            val def = BuiltinScenarioPacks.byId("$category.notification_controls")!!
            val item = ScenarioQueueBuilder.QueueItem(
                Scenario(def, true),
                pkg,
                "Player",
                category,
            )
            val ctx = ScenarioBatchSession.RunContext(
                artifacts = ru.vox.assistant.data.scenarios.ScenarioArtifactLedger(),
                isStopRequested = { false },
                localeIsRu = true,
            )
            val result = executor.execute(item, ctx)
            assertEquals("$pkg: ${result.error}", ScenarioRunStatus.PASSED, result.status)
            assertTrue(result.steps.any { it.stepId == "pause_again" })
        }
    }

    @Test
    fun notificationControls_unsupportedWithoutShadeMedia() = runTest {
        val pkg = MediaShadeFixtures.YA_MUSIC
        val media = FakeMediaCleanupDevice(pkg)
        // Player UI works, but the shade never exposes media controls for this package.
        val device = object : FakePlayerDevice(pkg, media) {
            override suspend fun click(node: DistilledNode, packageName: String, selfOnly: Boolean): Boolean {
                val ok = super.click(node, packageName, selfOnly)
                media.shade = emptyList()
                return ok
            }
        }
        val executor = BuiltinScenarioExecutor(device = device, media = media)
        val def = BuiltinScenarioPacks.byId("streaming_music.notification_controls")!!
        val item = ScenarioQueueBuilder.QueueItem(Scenario(def, true), pkg, "Ya", "streaming_music")
        val ctx = ScenarioBatchSession.RunContext(
            artifacts = ru.vox.assistant.data.scenarios.ScenarioArtifactLedger(),
            isStopRequested = { false },
            localeIsRu = true,
        )
        val result = executor.execute(item, ctx)
        assertEquals(ScenarioRunStatus.UNSUPPORTED, result.status)
        assertEquals("package_notification_unmatched", result.error)
    }

    @Test
    fun notificationControls_doesNotClickOtherPackagesShade() = runTest {
        val pkg = MediaShadeFixtures.YA_MUSIC
        val media = FakeMediaCleanupDevice(pkg)
        val foreignShade = MediaShadeFixtures.youtubeShade(playing = true)
        media.shade = foreignShade
        val device = object : FakePlayerDevice(pkg, media) {
            override suspend fun click(
                node: DistilledNode,
                packageName: String,
                selfOnly: Boolean,
            ): Boolean {
                val ok = super.click(node, packageName, selfOnly)
                // Keep a foreign package's shade so strict matching must reject it.
                media.shade = foreignShade
                return ok
            }
        }
        val executor = BuiltinScenarioExecutor(device = device, media = media)
        val def = BuiltinScenarioPacks.byId("streaming_music.notification_controls")!!
        val item = ScenarioQueueBuilder.QueueItem(Scenario(def, true), pkg, "Ya", "streaming_music")
        val ctx = ScenarioBatchSession.RunContext(
            artifacts = ru.vox.assistant.data.scenarios.ScenarioArtifactLedger(),
            isStopRequested = { false },
            localeIsRu = true,
        )
        val result = executor.execute(item, ctx)
        assertEquals(ScenarioRunStatus.UNSUPPORTED, result.status)
        assertEquals("package_notification_unmatched", result.error)
        assertTrue(media.clicks.isEmpty())
    }

    @Test
    fun packs_includeNotificationControlsForMediaCategories() {
        val ids = BuiltinScenarioPacks.all().map { it.id }.toSet()
        for (category in listOf(
            "local_music",
            "streaming_music",
            "local_video",
            "streaming_video",
            "audiobooks",
        )) {
            assertTrue(ids.contains("$category.notification_controls"))
        }
        assertEquals(3, BuiltinScenarioPacks.BUILTIN_PACK_VERSION)
    }
}
