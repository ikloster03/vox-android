package ru.vox.assistant.data.scenarios

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.assistant.data.mediacleanup.FakeMediaCleanupDevice
import ru.vox.assistant.data.mediacleanup.MediaShadeFixtures
import ru.vox.assistant.data.scenarios.profile.DeviceRomProfile
import ru.vox.feature.a11y.ScreenDistiller.DistilledNode

class MediaStartFixturesTest {

    private class Device(var screen: () -> List<DistilledNode>) : ScenarioDevice {
        var pkg: String? = null
        val pressed = mutableListOf<String>()
        var onClick: (String) -> Unit = {}
        override suspend fun launch(packageName: String) = true.also { pkg = packageName }
        override suspend fun read() = ScenarioScreen(pkg, if (pkg == null) emptyList() else screen())
        override suspend fun click(node: DistilledNode, packageName: String, selfOnly: Boolean): Boolean {
            val l = node.text ?: node.desc ?: node.viewId.orEmpty()
            pressed += l
            onClick(l)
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
        override fun nowMs() = 0L
        override fun localMinutes() = 600
    }

    private fun n(id: Int, text: String? = null, desc: String? = null, viewId: String? = null, t: Int = 400, clickable: Boolean = true) =
        DistilledNode(id, text = text, desc = desc, viewId = viewId, clickable = clickable, left = 0, top = t, right = 1000, bottom = t + 150)

    private suspend fun run(device: Device, id: String, pkg: String, profile: DeviceRomProfile = DeviceRomProfile.VERIFIED): ScenarioResult {
        val def = BuiltinScenarioPacks.byId(id)!!
        val item = ScenarioQueueBuilder.QueueItem(Scenario(def, true), pkg, "App", def.categoryId)
        return BuiltinScenarioExecutor(device, media = FakeMediaCleanupDevice(pkg), profile = profile)
            .execute(item, ScenarioBatchSession.RunContext(ScenarioArtifactLedger(), { false }, true))
    }

    private val vlc = "org.videolan.vlc"
    private val nav = listOf(n(90, "Видео", t = 2400), n(91, "Аудио", t = 2400))

    @Test
    fun vlc_emptyLibrary_isNoLocalMedia() = runTest {
        val device = Device { listOf(n(1, "Нет медиафайлов", clickable = false)) + nav }
        for (category in listOf("local_music", "local_video")) {
            val r = run(device, "$category.play_pause_next", vlc)
            assertEquals(ScenarioRunStatus.UNSUPPORTED, r.status)
            assertEquals("no_local_media", r.error)
        }
    }

    @Test
    fun vlc_permissionWall_isNotEmptyLibrary() = runTest {
        val device = Device {
            listOf(
                n(1, "Разрешите доступ к файлам", clickable = false, viewId = "permission_text"),
                n(2, "Разрешить", t = 800),
                n(3, "Не сейчас", t = 900),
            )
        }
        val r = run(device, "local_music.play_pause_next", vlc)
        assertEquals(ScenarioRunStatus.UNSUPPORTED, r.status)
        assertEquals("media_permission_blocked", r.error)
    }

    @Test
    fun vlc_audioOpensTracksAndPlaysFirstItem() = runTest {
        var mode = "home"
        val device = Device {
            when (mode) {
                "home" -> nav
                "audio" -> listOf(n(1, "Исполнители", t = 150), n(2, "Треки", t = 150), n(3, "Артист", viewId = "container")) + nav
                "tracks" -> listOf(n(2, "Треки", t = 150), n(4, "song.mp3", viewId = "container")) + nav
                "playing" -> listOf(n(5, desc = "Пауза", t = 2000))
                else -> listOf(n(5, desc = "Воспроизвести", t = 2000))
            }
        }
        device.onClick = {
            mode = when (it) {
                "Аудио" -> "audio"
                "Треки" -> "tracks"
                "song.mp3" -> "playing"
                "Пауза" -> "paused"
                else -> mode
            }
        }
        val r = run(device, "local_music.play_pause_next", vlc)
        assertEquals(r.error, ScenarioRunStatus.PASSED, r.status)
        assertEquals(listOf("Аудио", "Треки", "song.mp3", "Пауза"), device.pressed)
    }

    @Test
    fun vlc_videoPlaysFirstItemFromNonEmptyLibrary() = runTest {
        var mode = "home"
        val device = Device {
            when (mode) {
                "home" -> nav
                "video" -> listOf(n(1, "movie.mkv", viewId = "video_item", t = 400)) + nav
                "playing" -> listOf(n(2, desc = "Пауза", t = 2000), n(3, desc = "Следующий", t = 2100))
                "paused" -> listOf(n(2, desc = "Воспроизвести", t = 2000), n(3, desc = "Следующий", t = 2100))
                else -> listOf(n(2, desc = "Воспроизвести", t = 2000))
            }
        }
        device.onClick = {
            mode = when (it) {
                "Видео" -> "video"
                "movie.mkv" -> "playing"
                "Пауза" -> "paused"
                "Следующий" -> "playing"
                else -> mode
            }
        }
        val r = run(device, "local_video.play_pause_next", vlc)
        assertEquals(r.error, ScenarioRunStatus.PASSED, r.status)
        assertEquals(listOf("Видео", "movie.mkv", "Пауза", "Следующий"), device.pressed)
    }

    /**
     * Non-empty VLC library path the owner will use after adding music/video:
     * play → pause → notification controls → cleanup pause, for both audio and video.
     */
    @Test
    fun vlc_nonEmptyLibrary_audioAndVideo_playPauseNotificationCleanup() = runTest {
        for ((category, tab, itemLabel) in listOf(
            Triple("local_music", "Аудио", "song.mp3"),
            Triple("local_video", "Видео", "movie.mkv"),
        )) {
            var mode = "home"
            var playing = false
            val media = FakeMediaCleanupDevice(vlc).apply {
                shade = MediaShadeFixtures.vlcShade(playing = false)
            }
            val device = Device {
                when (mode) {
                    "home" -> nav
                    "library" -> if (category == "local_music") {
                        listOf(
                            n(1, "Треки", t = 150),
                            n(2, itemLabel, viewId = "container", t = 400),
                        ) + nav
                    } else {
                        listOf(n(1, itemLabel, viewId = "video_item", t = 400)) + nav
                    }
                    "tracks" -> listOf(n(1, "Треки", t = 150), n(2, itemLabel, viewId = "container", t = 400)) + nav
                    else -> listOf(
                        n(10, desc = if (playing) "Пауза" else "Воспроизвести", t = 2000),
                        n(11, desc = "Следующий", t = 2100),
                    )
                }
            }
            device.onClick = {
                when (it) {
                    tab -> mode = if (category == "local_music") "library" else "library"
                    "Треки" -> mode = "tracks"
                    itemLabel, "Воспроизвести" -> {
                        mode = "playing"
                        playing = true
                        media.musicActive = true
                        media.sessions.clear()
                        media.addPlayingSession(vlc)
                        media.shade = MediaShadeFixtures.vlcShade(playing = true)
                    }
                    "Пауза" -> {
                        playing = false
                        media.musicActive = false
                        media.sessions.replaceAll { s ->
                            if (s.id.packageName == vlc) s.copy(playing = false) else s
                        }
                        media.shade = MediaShadeFixtures.vlcShade(playing = false)
                    }
                    "Следующий" -> playing = true
                }
            }
            val defPlay = BuiltinScenarioPacks.byId("$category.play_pause_next")!!
            val defNotif = BuiltinScenarioPacks.byId("$category.notification_controls")!!
            val defPause = BuiltinScenarioPacks.byId("$category.pause")!!
            val ledger = ScenarioArtifactLedger()
            val ctx = ScenarioBatchSession.RunContext(ledger, { false }, true)
            val executor = BuiltinScenarioExecutor(device, media = media)
            fun item(def: ru.vox.assistant.data.scenarios.ScenarioDefinition) =
                ScenarioQueueBuilder.QueueItem(Scenario(def, true), vlc, "VLC", category)

            val play = executor.execute(item(defPlay), ctx)
            assertEquals("$category play: ${play.error}", ScenarioRunStatus.PASSED, play.status)

            // Reset UI so notification scenario can start playback again.
            mode = "home"
            playing = false
            media.sessions.clear()
            media.shade = MediaShadeFixtures.vlcShade(false)
            val notif = executor.execute(item(defNotif), ctx)
            assertEquals("$category notif: ${notif.error}", ScenarioRunStatus.PASSED, notif.status)
            assertTrue(notif.steps.any { it.stepId == "pause_again" && it.status == ScenarioRunStatus.PASSED })

            val cleanup = executor.execute(
                item(defPause),
                ScenarioBatchSession.RunContext(ledger, { false }, true, isCleanup = true),
            )
            assertEquals("$category cleanup: ${cleanup.error}", ScenarioRunStatus.PASSED, cleanup.status)
            assertTrue(media.sessions.none { it.playing })
        }
    }

    @Test
    fun vlc_permissionScreen_isSkippedWithoutGranting() = runTest {
        var onboarding = true
        val device = Device {
            if (onboarding) {
                listOf(n(1, "Нужно разрешение на доступ к файлам", clickable = false), n(2, "Разрешить", t = 1000), n(3, "Пропустить", t = 1300))
            } else {
                listOf(n(4, "Нет медиафайлов", clickable = false)) + nav
            }
        }
        device.onClick = { if (it == "Пропустить") onboarding = false }
        val r = run(device, "local_video.play_pause_next", vlc)
        assertEquals("no_local_media", r.error)
        assertFalse("Разрешить" in device.pressed)
    }

    @Test
    fun yandexMusic_startsMyVibe() = runTest {
        var playing = false
        val device = Device {
            listOf(
                n(1, "Моя волна", clickable = false),
                n(2, desc = if (playing) "Пауза" else "Воспроизвести", viewId = "vibe_play_button", t = 600),
            )
        }
        device.onClick = { playing = it == "Воспроизвести" }
        val r = run(device, "streaming_music.play_pause_next", "ru.yandex.music")
        assertEquals(r.error, ScenarioRunStatus.PASSED, r.status)
        assertEquals(listOf("Воспроизвести", "Пауза"), device.pressed)
    }

    @Test
    fun genericProfile_usesAgentFallbackForReadOnlyScenario() = runTest {
        var shown = false
        val device = Device { listOf(n(1, if (shown) "+12°" else "Загрузка", clickable = false)) }
        val def = BuiltinScenarioPacks.byId("weather.read_temperature")!!
        val item = ScenarioQueueBuilder.QueueItem(Scenario(def, true), "org.example.weather", "Погода", def.categoryId)
        val executor = BuiltinScenarioExecutor(device, profile = DeviceRomProfile.EMPTY) { q, _, _ ->
            shown = true
            ScenarioResult(q.scenario.id, q.categoryId, q.packageName, q.appLabel, ScenarioRunStatus.PASSED)
        }
        val r = executor.execute(item, ScenarioBatchSession.RunContext(ScenarioArtifactLedger(), { false }, true))
        assertEquals(ScenarioRunStatus.PASSED, r.status)
        assertEquals("generic", r.strategy)
        assertEquals("agent_fallback", r.steps.last().stepId)
    }
}
