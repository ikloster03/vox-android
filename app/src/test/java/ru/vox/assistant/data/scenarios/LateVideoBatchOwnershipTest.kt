package ru.vox.assistant.data.scenarios

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.assistant.data.mediacleanup.FakeMediaCleanupDevice
import ru.vox.assistant.data.mediacleanup.MediaCleanupRunner
import ru.vox.assistant.data.mediacleanup.MediaShadeFixtures
import ru.vox.feature.a11y.ScreenDistiller.DistilledNode

@OptIn(ExperimentalCoroutinesApi::class)
class LateVideoBatchOwnershipTest {

    private val vlc = "org.videolan.vlc"

    private fun item(id: String, pkg: String = vlc, category: String = "local_video") =
        ScenarioQueueBuilder.QueueItem(
            Scenario(BuiltinScenarioPacks.byId(id)!!, true),
            pkg,
            if (pkg == vlc) "VLC" else "App",
            category,
        )

    private class VlcDevice(
        val media: FakeMediaCleanupDevice,
        var allowStart: Boolean,
        var playing: Boolean = false,
    ) : ScenarioDevice {
        var mode = "home"
        var foreground: String? = "org.videolan.vlc"
        var pauseClicks = 0

        fun startPlaying() {
            playing = true
            mode = "playing"
            media.musicActive = true
            if (media.sessions.none { it.id.packageName.equals(media.packageName, true) }) {
                media.addPlayingSession(media.packageName, title = "clip.mp4")
            } else {
                for (i in media.sessions.indices) {
                    val s = media.sessions[i]
                    if (s.id.packageName.equals(media.packageName, true)) {
                        media.sessions[i] = s.copy(playing = true)
                    }
                }
            }
            media.appNodes = MediaShadeFixtures.vlcPipPlayer()
            media.shade = MediaShadeFixtures.vlcShade(playing = true)
        }

        fun stopPlaying() {
            playing = false
            mode = "paused"
            media.musicActive = false
            for (i in media.sessions.indices) {
                val s = media.sessions[i]
                if (s.id.packageName.equals(media.packageName, true)) {
                    media.sessions[i] = s.copy(playing = false)
                }
            }
            media.appNodes = emptyList()
            media.shade = MediaShadeFixtures.vlcShade(playing = false)
        }

        private fun syncFromMedia() {
            val sessionPlaying = media.sessions.any {
                it.id.packageName.equals(media.packageName, true) && it.playing
            }
            if (!sessionPlaying && !media.musicActive && playing) stopPlaying()
            if (sessionPlaying && !playing) startPlaying()
        }

        override suspend fun launch(packageName: String): Boolean {
            foreground = packageName
            media.foreground = packageName
            return true
        }

        override suspend fun read(): ScenarioScreen {
            syncFromMedia()
            return ScenarioScreen(
                foreground,
                if (foreground ==
                    "org.videolan.vlc"
                ) {
                    nodes()
                } else {
                    emptyList()
                },
            )
        }

        override suspend fun click(
            node: DistilledNode,
            packageName: String,
            selfOnly: Boolean,
        ): Boolean {
            val label = node.text ?: node.desc.orEmpty()
            when {
                label == "Видео" -> mode = "video"
                node.viewId == "video_item" || label == "clip.mp4" -> {
                    if (allowStart) startPlaying() else mode = "video"
                }
                label.equals("Пауза", true) ||
                    label.equals("Pause", true) ||
                    node.viewId == "play_pause" -> {
                    pauseClicks++
                    stopPlaying()
                }
                label.equals("Следующий", true) || label.equals("Next", true) -> Unit
            }
            return true
        }

        override suspend fun longClick(node: DistilledNode, packageName: String) = false
        override suspend fun setText(node: DistilledNode, packageName: String, text: String) = false
        override suspend fun stepPicker(
            node: DistilledNode,
            packageName: String,
            forward: Boolean,
        ) = false
        override suspend fun scroll(packageName: String, down: Boolean) = false
        override suspend fun back() = true
        override suspend fun settle(ms: Long, ticking: Boolean) = Unit
        override suspend fun setAlarm(packageName: String, hour: Int, minute: Int, label: String) =
            false
        override suspend fun setTimer(packageName: String, seconds: Int, label: String) = false
        override suspend fun openUrl(packageName: String, url: String) = false
        override fun nowMs() = 0L
        override fun localMinutes() = 600

        private fun nodes(): List<DistilledNode> {
            val nav = listOf(
                DistilledNode(
                    90,
                    text = "Видео",
                    clickable = true,
                    selected = mode != "home",
                    left = 0,
                    top = 2400,
                    right = 300,
                    bottom = 2500,
                ),
                DistilledNode(
                    91,
                    text = "Аудио",
                    clickable = true,
                    left = 300,
                    top = 2400,
                    right = 600,
                    bottom = 2500,
                ),
            )
            return when {
                playing -> listOf(
                    DistilledNode(
                        2,
                        desc = "Пауза",
                        clickable = true,
                        viewId = "play_pause",
                        left = 400,
                        top = 2000,
                        right = 600,
                        bottom = 2200,
                    ),
                    DistilledNode(
                        3,
                        desc = "Следующий",
                        clickable = true,
                        left = 700,
                        top = 2000,
                        right = 900,
                        bottom = 2200,
                    ),
                ) + nav
                mode == "video" || mode == "paused" -> listOf(
                    DistilledNode(
                        1,
                        text = "clip.mp4",
                        clickable = true,
                        viewId = "video_item",
                        left = 0,
                        top = 400,
                        right = 1000,
                        bottom = 600,
                    ),
                    DistilledNode(
                        2,
                        desc = "Воспроизвести",
                        clickable = true,
                        viewId = "play",
                        left = 400,
                        top = 2000,
                        right = 600,
                        bottom = 2200,
                    ),
                    DistilledNode(
                        3,
                        desc = "Следующий",
                        clickable = true,
                        left = 700,
                        top = 2000,
                        right = 900,
                        bottom = 2200,
                    ),
                ) + nav
                else -> nav
            }
        }
    }

    private fun session(
        scope: kotlinx.coroutines.test.TestScope,
        items: List<ScenarioQueueBuilder.QueueItem>,
        media: FakeMediaCleanupDevice,
        execute: suspend (
            ScenarioQueueBuilder.QueueItem,
            ScenarioBatchSession.RunContext,
        ) -> ScenarioResult,
    ): ScenarioBatchSession {
        val dispatcher = UnconfinedTestDispatcher(scope.testScheduler)
        return ScenarioBatchSession(
            scope = scope,
            buildQueue = { ScenarioQueueBuilder.Result(items, emptyList(), 1L) },
            executeScenario = execute,
            writeSummaryFile = { null },
            launchDispatcher = dispatcher,
            workDispatcher = dispatcher,
            betweenDelayMs = 0L,
            mediaCleanup = MediaCleanupRunner(media),
        )
    }

    @Test
    fun latePlaybackAfterFailedStart_nextScenarioPausesAndContinues() = runTest {
        val media = FakeMediaCleanupDevice(vlc).apply {
            sessionAccess = false
            processRunning = false
            shade = MediaShadeFixtures.vlcShade(playing = false)
        }
        val device = VlcDevice(media, allowStart = false)
        val executor = BuiltinScenarioExecutor(device, media = media)
        var pausesBeforeNext = 0
        val session = session(
            this,
            listOf(item("local_video.play_pause_next"), item("local_video.notification_controls")),
            media,
        ) { q, ctx ->
            if (q.scenario.id == "local_video.notification_controls") {
                // Playback appears after the first scenario already failed.
                device.allowStart = true
                device.startPlaying()
                pausesBeforeNext = device.pauseClicks + media.a11yPauses + media.pausedSessions.size
            }
            executor.execute(q, ctx)
        }
        assertTrue(session.start())
        advanceUntilIdle()
        val results = session.state.value.results
        assertEquals(ScenarioRunStatus.FAILED, results[0].status)
        assertTrue(
            results[0].error == "media_not_playing" || results[0].error == "playback_undetected",
        )
        val next = results.first { it.scenarioId == "local_video.notification_controls" }
        assertFalse(
            "late owned playback must not skip as already_in_use",
            next.error == "already_in_use",
        )
        val pausesAfter = device.pauseClicks + media.a11yPauses + media.pausedSessions.size
        assertTrue("late VLC playback must be paused", pausesAfter > pausesBeforeNext)
    }

    @Test
    fun foreignPlaybackNeverStartedByBatch_isAlreadyInUseAndNotPaused() = runTest {
        val media = FakeMediaCleanupDevice(vlc).apply {
            sessionAccess = false
            processRunning = false
            trackedWindows = setOf(vlc)
            addPlayingSession(vlc, title = "user.mp4")
            shade = MediaShadeFixtures.vlcShade(playing = true)
            appNodes = MediaShadeFixtures.vlcPipPlayer()
        }
        val device = VlcDevice(media, allowStart = true, playing = true).apply { mode = "playing" }
        val executor = BuiltinScenarioExecutor(device, media = media)
        val session = session(
            this,
            listOf(item("local_video.play_pause_next")),
            media,
        ) { q, ctx -> executor.execute(q, ctx) }
        assertTrue(session.start())
        advanceUntilIdle()
        val r = session.state.value.results.single()
        assertEquals(ScenarioRunStatus.SKIPPED, r.status)
        assertEquals("already_in_use", r.error)
        assertEquals("n/a", r.appClosed)
        assertTrue(r.cleanupDetail.orEmpty().contains("foreign_playback"))
        assertEquals(0, media.kills)
        assertTrue(media.recentsActions.isEmpty())
        assertTrue(vlc in media.recentsPackages)
        assertTrue("user playback must not be paused", device.playing)
        assertTrue(media.sessions.any { it.playing })
        assertEquals(0, device.pauseClicks)
        assertEquals(0, media.a11yPauses)
        assertTrue(media.pausedSessions.isEmpty())
    }

    @Test
    fun ownershipReleasedAfterConfirmedPauseAndClose() = runTest {
        val media = FakeMediaCleanupDevice(vlc).apply {
            sessionAccess = true
            processRunning = false
            shade = MediaShadeFixtures.vlcShade(playing = false)
        }
        val device = VlcDevice(media, allowStart = true)
        val executor = BuiltinScenarioExecutor(device, media = media)
        var ownsAfterClose: Boolean? = null
        val queue = listOf(
            item("local_video.play_pause_next"),
            item("browser.open_and_read_title", "com.android.chrome", "browser"),
        )
        val session = session(this, queue, media) { q, ctx ->
            if (q.packageName == "com.android.chrome") {
                ownsAfterClose = ctx.batchOwnsMediaPackage(vlc)
                ScenarioResult(
                    q.scenario.id,
                    q.categoryId,
                    q.packageName,
                    q.appLabel,
                    ScenarioRunStatus.PASSED,
                )
            } else {
                executor.execute(q, ctx)
            }
        }
        assertTrue(session.start())
        advanceUntilIdle()
        val first = session.state.value.results.first {
            it.scenarioId ==
                "local_video.play_pause_next"
        }
        assertEquals(
            "first VLC scenario must actually start media: ${first.error}",
            ScenarioRunStatus.PASSED,
            first.status,
        )
        assertEquals("yes", first.appClosed)
        assertEquals(
            "yes",
            first.mediaPaused,
        )
        assertEquals(false, ownsAfterClose)
    }

    @Test
    fun ownershipKeptWhenCloseUnknown() = runTest {
        val media = FakeMediaCleanupDevice(vlc).apply {
            sessionAccess = true
            processRunning = null
            recentsPackages.clear()
            shade = MediaShadeFixtures.vlcShade(playing = false)
        }
        val device = VlcDevice(media, allowStart = true)
        val executor = BuiltinScenarioExecutor(device, media = media)
        var ownsAfterClose: Boolean? = null
        val queue = listOf(
            item("local_video.play_pause_next"),
            item("browser.open_and_read_title", "com.android.chrome", "browser"),
        )
        val session = session(this, queue, media) { q, ctx ->
            if (q.packageName == "com.android.chrome") {
                ownsAfterClose = ctx.batchOwnsMediaPackage(vlc)
                ScenarioResult(
                    q.scenario.id,
                    q.categoryId,
                    q.packageName,
                    q.appLabel,
                    ScenarioRunStatus.PASSED,
                )
            } else {
                executor.execute(q, ctx)
            }
        }
        assertTrue(session.start())
        advanceUntilIdle()
        val first = session.state.value.results.first {
            it.scenarioId ==
                "local_video.play_pause_next"
        }
        assertEquals(
            "first VLC scenario must actually start media: ${first.error}",
            ScenarioRunStatus.PASSED,
            first.status,
        )
        assertEquals("no", first.appClosed)
        assertEquals(true, ownsAfterClose)
    }
}
