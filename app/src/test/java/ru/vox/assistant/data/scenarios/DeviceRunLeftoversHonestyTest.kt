package ru.vox.assistant.data.scenarios

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.assistant.data.mediacleanup.FakeMediaCleanupDevice
import ru.vox.assistant.data.mediacleanup.MediaNotificationControlsRunner
import ru.vox.assistant.data.mediacleanup.MediaSessionId
import ru.vox.assistant.data.mediacleanup.MediaSessionInfo
import ru.vox.assistant.data.mediacleanup.MediaShadeFixtures
import ru.vox.assistant.data.scenarios.ScenarioScreenVerifiers as V
import ru.vox.assistant.data.scenarios.ScenarioScreenVerifiers.RunState
import ru.vox.assistant.data.scenarios.profile.DeviceRomProfile
import ru.vox.core.data.scenarios.ScenarioLeftoverKinds
import ru.vox.feature.a11y.ScreenDistiller.DistilledNode

/**
 * Regressions for the 2026-12-30 23:53 MSK device-run leftovers / honesty fixes.
 */
class DeviceRunLeftoversHonestyTest {

    private fun item(id: String, device: FakeClockDevice) = ScenarioQueueBuilder.QueueItem(
        Scenario(BuiltinScenarioPacks.byId(id)!!, true),
        device.pkg,
        "Clock",
        "clocks",
    )

    private fun ctx(
        cleanup: Boolean = false,
        ledger: ScenarioArtifactLedger = ScenarioArtifactLedger(),
        confirmed: Set<ScenarioArtifactKind> = emptySet(),
    ) = ScenarioBatchSession.RunContext(
        ledger,
        { false },
        true,
        isCleanup = cleanup,
        confirmedKinds = confirmed,
    )

    private fun confirmed(vararg kinds: ScenarioArtifactKind) = ctx(confirmed = kinds.toSet())

    @Test
    fun timerStart_switchesAwayFromRunningStopwatch() = runTest {
        val device = FakeClockDevice().apply {
            tab = "Секундомер"
            stopwatch = "running"
        }
        val result = BuiltinScenarioExecutor(device)
            .execute(item("clocks.timer.start", device), confirmed(ScenarioArtifactKind.TIMER))
        assertEquals(result.error, ScenarioRunStatus.PASSED, result.status)
        assertEquals("Таймер", device.tab)
        assertEquals("running", device.timer)
    }

    @Test
    fun stopwatchStart_switchesAwayFromRunningTimer() = runTest {
        val device = FakeClockDevice().apply {
            tab = "Таймер"
            timer = "running"
            timerMinutes = 5
        }
        val result = BuiltinScenarioExecutor(device)
            .execute(
                item("clocks.stopwatch.start", device),
                confirmed(ScenarioArtifactKind.STOPWATCH),
            )
        assertEquals(result.error, ScenarioRunStatus.PASSED, result.status)
        assertEquals("Секундомер", device.tab)
        assertEquals("running", device.stopwatch)
    }

    @Test
    fun alarmCreate_recoversFromSelectionModeAtOpen() = runTest {
        val device = FakeClockDevice().apply { openInSelection = true }
        val result = BuiltinScenarioExecutor(device)
            .execute(item("clocks.alarm.create", device), confirmed(ScenarioArtifactKind.ALARM))
        assertEquals(result.error, ScenarioRunStatus.PASSED, result.status)
        assertTrue(device.alarms.any { it.label == BuiltinScenarioPacks.VOX_TEST_LABEL })
    }

    @Test
    fun alarmCreate_waitsForDelayedTabs() = runTest {
        val device = FakeClockDevice().apply { tabsHiddenUntilSettles = 2 }
        val result = BuiltinScenarioExecutor(device)
            .execute(item("clocks.alarm.create", device), confirmed(ScenarioArtifactKind.ALARM))
        assertEquals(result.error, ScenarioRunStatus.PASSED, result.status)
    }

    @Test
    fun alreadyOnAlarmPage_withoutSelectedTab_counts() {
        val device = FakeClockDevice().apply {
            tabs = emptyList()
            tab = "Будильник"
        }
        assertTrue(V.clockPageShows(device.nodes(), V.ClockTab.ALARM))
    }

    @Test
    fun stopwatchUnknown_neverPasses() = runTest {
        val device = FakeClockDevice()
        val executor = BuiltinScenarioExecutor(device)
        val context = ctx()
        assertEquals(
            ScenarioRunStatus.PASSED,
            executor.execute(item("clocks.stopwatch.start", device), context).status,
        )
        // After a real start, force the post-reset UNKNOWN surface.
        device.stopwatchUnknownAfterStop = true
        val stop = executor.execute(
            item("clocks.stopwatch.stop", device),
            ctx(true, context.artifacts),
        )
        assertEquals(ScenarioRunStatus.FAILED, stop.status)
        assertEquals("clock_unknown", stop.error)
        assertEquals("stopwatch", stop.leftover)
        assertNotNull(stop.diag)
        assertFalse(stop.diag.orEmpty().contains("Мария"))
    }

    @Test
    fun positiveZeroStopwatch_isIdle() {
        val device = FakeClockDevice().apply {
            tab = "Секундомер"
            stopwatch = "idle"
        }
        assertEquals(RunState.IDLE, V.runState(device.nodes()))
        assertTrue(V.isPositiveStopwatchIdle(device.nodes()))
    }

    @Test
    fun unrecordedCity_isNotDeleted() = runTest {
        val device = FakeClockDevice().apply { cities += "Париж" }
        val store = InMemoryScenarioLeftoverStore()
        val ledger = ScenarioArtifactLedger()
        // Artifact for a different city than the user's Paris.
        ledger.put(
            ScenarioArtifact(
                ScenarioArtifactKind.WORLD_CITY,
                device.pkg,
                "Сеул",
                1L,
                verified = true,
            ),
        )
        runBlocking { store.put(device.pkg, ScenarioLeftoverKinds.WORLD_CITY, "Сеул", 1L) }
        device.cities += "Сеул"
        val before = device.cities.toList()
        val result = BuiltinScenarioExecutor(device, leftovers = store)
            .execute(item("clocks.worldclock.remove_city", device), ctx(true, ledger))
        assertEquals(result.error, ScenarioRunStatus.PASSED, result.status)
        assertTrue("Париж" in device.cities)
        assertFalse("Сеул" in device.cities)
        assertEquals(before.filter { it != "Сеул" }.sorted(), device.cities.sorted())
    }

    @Test
    fun leftoverCity_cleanedWhenOnlyAlarmConfirmed() = runTest {
        val device = FakeClockDevice().apply { cities += "Токио" }
        val store = InMemoryScenarioLeftoverStore()
        runBlocking { store.put(device.pkg, ScenarioLeftoverKinds.WORLD_CITY, "Токио", 1L) }
        // Deletes confirmed for alarms only — stale city store must still be swept.
        val result = BuiltinScenarioExecutor(device, leftovers = store)
            .execute(item("clocks.alarm.create", device), confirmed(ScenarioArtifactKind.ALARM))
        assertEquals(result.error, ScenarioRunStatus.PASSED, result.status)
        assertFalse("Токио" in device.cities)
        assertTrue(
            runBlocking {
                store.list(device.pkg, ScenarioLeftoverKinds.WORLD_CITY)
            }.isEmpty(),
        )
    }

    @Test
    fun report_includesVersionAndPrivacySafeDiag() {
        val summary = ScenarioBatchSummary(
            batchStatus = ScenarioBatchStatus.COMPLETED_WITH_ERRORS,
            results = listOf(
                ScenarioResult(
                    scenarioId = "clocks.stopwatch.stop",
                    categoryId = "clocks",
                    packageName = "com.android.deskclock",
                    appLabel = "Часы",
                    status = ScenarioRunStatus.FAILED,
                    error = "clock_unknown",
                    leftover = "stopwatch",
                    diag = "tabs=4;selected=1;selection=no;alarms=0;ids=btn_reset;" +
                        "cls=ImageButton;clock_state=unknown",
                    cleanupDetail = "cleanup_reason=artifact_unidentified",
                ),
            ),
            startedAtMs = 0L,
            finishedAtMs = 1L,
            voxVersion = "0.29.0",
            voxVersionCode = 2900,
            clockLeftovers = listOf("stopwatch", "world_city"),
        )
        val text = ScenarioBatchSummaryFormatter.formatRedacted(summary, localeIsRu = true)
        assertTrue(text.contains("version=0.29.0"))
        assertTrue(text.contains("versionCode=2900"))
        assertTrue(text.contains("diag=tabs=4"))
        assertTrue(text.contains("cleanup_detail="))
        assertFalse(text.contains("Часы"))
        assertFalse(text.contains("Мама"))
        assertFalse(text.contains("Токио"))
    }

    @Test
    fun sanitizeDiag_dropsPersonalText() {
        val dirty = "tabs=4;ids=btn;city=Токио;name=Мария Иванова;clock_state=unknown"
        val clean = ScenarioBatchSummaryFormatter.sanitizeDiag(dirty)
        assertTrue(clean.contains("tabs=4"))
        assertTrue(clean.contains("clock_state=unknown"))
        assertFalse(clean.contains("Токио"))
        assertFalse(clean.contains("Мария"))
    }

    @Test
    fun notificationAccessOff_reportsSpecificReason_andDoesNotClick() {
        val target = "com.android.chrome"
        val device = FakeMediaCleanupDevice(target).apply {
            sessionAccess = false
            // Shade only has YouTube — never press foreign controls for Chrome.
            shade = MediaShadeFixtures.youtubeShade(playing = true)
        }
        val result = MediaNotificationControlsRunner(device).run(target)
        assertEquals(MediaNotificationControlsRunner.Outcome.UNSUPPORTED, result.outcome)
        assertTrue(result.reason.contains("notification_access_off"))
        assertTrue(result.reason.contains("package_notification_unmatched"))
        assertTrue(device.clicks.isEmpty())
    }

    @Test
    fun yandexLoginWall_isDistinctReason() {
        val reason = MediaStartStrategy.forApp("ru.yandex.music", "music")
            .playbackBlockerReason(
                listOf(
                    DistilledNode(
                        1,
                        text = "Войти",
                        clickable = true,
                        left = 0,
                        top = 400,
                        right = 200,
                        bottom = 500,
                    ),
                ),
            )
        assertEquals("media_login_required", reason)
    }

    @Test
    fun yandexHomeWithPlusBanner_isNotBlockerBeforePlay() {
        val strategy = MediaStartStrategy.forApp("ru.yandex.music", "music")
        val home = listOf(
            DistilledNode(
                1,
                text = "Plus",
                clickable = true,
                viewId = "banner_plus",
                left = 0,
                top = 100,
                right = 400,
                bottom = 180,
            ),
            DistilledNode(
                2,
                text = "Премиум хиты",
                clickable = true,
                viewId = "playlist_item",
                left = 0,
                top = 400,
                right = 800,
                bottom = 520,
            ),
            DistilledNode(
                3,
                text = "Входящие плейлисты",
                clickable = false,
                viewId = "section_title",
                left = 0,
                top = 300,
                right = 600,
                bottom = 360,
            ),
            DistilledNode(
                4,
                text = "Купить билеты",
                clickable = false,
                viewId = "track_title",
                left = 0,
                top = 600,
                right = 700,
                bottom = 660,
            ),
            DistilledNode(
                5,
                desc = "Моя волна",
                clickable = true,
                viewId = "vibe_play",
                left = 400,
                top = 1800,
                right = 700,
                bottom = 2000,
            ),
        )
        assertEquals(null, strategy.playbackBlockerReason(home))
        assertNotNull(strategy.vibeControl(home) ?: strategy.playControl(home))
    }

    @Test
    fun blankStopwatch_isNotPositiveIdle() {
        val blank = listOf(
            DistilledNode(
                1,
                text = "Секундомер",
                clickable = true,
                selected = true,
                left = 0,
                top = 2500,
                right = 300,
                bottom = 2600,
            ),
        )
        assertFalse(V.isPositiveStopwatchIdle(blank))
        assertEquals(RunState.UNKNOWN, V.runState(blank))
    }

    @Test
    fun wrongTabTimerPickers_notStopwatchIdle() {
        val timer = listOf(
            DistilledNode(
                1,
                text = "Таймер",
                clickable = true,
                selected = true,
                left = 0,
                top = 2500,
                right = 300,
                bottom = 2600,
            ),
            DistilledNode(
                2,
                text = "0",
                cls = "NumberPicker",
                viewId = "minute",
                left = 400,
                top = 500,
                right = 700,
                bottom = 700,
            ),
            DistilledNode(
                3,
                desc = "Старт",
                clickable = true,
                left = 400,
                top = 2000,
                right = 600,
                bottom = 2200,
            ),
        )
        assertFalse(V.isPositiveStopwatchIdle(timer))
        assertTrue(V.clockPageShows(timer, V.ClockTab.TIMER))
        assertFalse(V.clockPageShows(timer, V.ClockTab.STOPWATCH))
    }

    @Test
    fun unlabeledRoundOnPausedStopwatch_isNotPositiveIdle() {
        val paused = listOf(
            DistilledNode(
                1,
                text = "Секундомер",
                clickable = true,
                selected = true,
                left = 0,
                top = 2500,
                right = 300,
                bottom = 2600,
            ),
            DistilledNode(2, text = "00:12.34", left = 40, top = 400, right = 400, bottom = 480),
            DistilledNode(
                3,
                cls = "ImageView",
                clickable = true,
                left = 500,
                top = 1900,
                right = 700,
                bottom = 2100,
            ),
            DistilledNode(
                4,
                desc = "Сброс",
                clickable = true,
                left = 200,
                top = 2100,
                right = 400,
                bottom = 2300,
            ),
            DistilledNode(
                5,
                text = "Круг",
                viewId = "lap",
                left = 40,
                top = 800,
                right = 200,
                bottom = 880,
            ),
        )
        assertFalse(V.isPositiveStopwatchIdle(paused))
    }

    @Test
    fun runningStopwatch_isNotTimerPage() {
        val stopwatchRunning = listOf(
            DistilledNode(
                1,
                text = "Секундомер",
                clickable = true,
                selected = false,
                left = 0,
                top = 2500,
                right = 300,
                bottom = 2600,
            ),
            DistilledNode(
                2,
                text = "Таймер",
                clickable = true,
                selected = false,
                left = 300,
                top = 2500,
                right = 600,
                bottom = 2600,
            ),
            DistilledNode(3, text = "00:05.12", left = 40, top = 400, right = 400, bottom = 480),
            DistilledNode(
                4,
                desc = "Пауза",
                clickable = true,
                left = 400,
                top = 2000,
                right = 600,
                bottom = 2200,
            ),
            DistilledNode(
                5,
                text = "Круг",
                viewId = "lap",
                left = 40,
                top = 800,
                right = 200,
                bottom = 880,
            ),
        )
        assertFalse(V.clockPageShows(stopwatchRunning, V.ClockTab.TIMER))
        assertTrue(V.hasStopwatchUnique(stopwatchRunning))
    }

    @Test
    fun worldPage_isNeverAlarm() {
        val world = listOf(
            DistilledNode(
                1,
                text = "Мировые часы",
                clickable = true,
                selected = true,
                left = 0,
                top = 2500,
                right = 300,
                bottom = 2600,
            ),
            DistilledNode(
                2,
                text = "Будильник",
                clickable = true,
                selected = false,
                left = 300,
                top = 2500,
                right = 600,
                bottom = 2600,
            ),
            DistilledNode(
                3,
                text = "Токио",
                viewId = "city_name",
                left = 40,
                top = 400,
                right = 400,
                bottom = 480,
            ),
        )
        assertTrue(V.clockPageShows(world, V.ClockTab.WORLD))
        assertFalse(V.clockPageShows(world, V.ClockTab.ALARM))
    }

    @Test
    fun reasonHint_notificationAccessOff_isPossibleCause() {
        val hint = ScenarioBatchCopy.reasonHint(
            "notification_access_off;package_notification_unmatched",
            localeIsRu = true,
        )
        assertNotNull(hint)
        assertTrue(hint!!.startsWith("Возможная причина"))
        assertTrue(hint.contains("уведомлен"))
    }

    @Test
    fun batchOwnedMedia_isNotAlreadyInUse() = runTest {
        val pkg = "org.videolan.vlc"
        val nodes = mutableListOf(
            DistilledNode(
                1,
                text = "Видео",
                clickable = true,
                selected = true,
                left = 0,
                top = 2400,
                right = 300,
                bottom = 2500,
            ),
            DistilledNode(
                2,
                text = "clip.mp4",
                clickable = true,
                viewId = "video_item",
                left = 0,
                top = 400,
                right = 1000,
                bottom = 600,
            ),
            DistilledNode(
                3,
                desc = "Пауза",
                clickable = true,
                viewId = "play_pause",
                left = 400,
                top = 2000,
                right = 600,
                bottom = 2200,
            ),
        )
        val device = object : ScenarioDevice {
            var foreground: String? = null
            override suspend fun launch(packageName: String) =
                true.also { foreground = packageName }
            override suspend fun read() = ScenarioScreen(
                foreground,
                if (foreground ==
                    pkg
                ) {
                    nodes
                } else {
                    emptyList()
                },
            )
            override suspend fun click(
                node: DistilledNode,
                packageName: String,
                selfOnly: Boolean,
            ): Boolean {
                if (node.desc == "Пауза" || node.viewId == "play_pause") {
                    nodes[2] = nodes[2].copy(desc = "Воспроизвести", viewId = "play")
                }
                return true
            }
            override suspend fun longClick(node: DistilledNode, packageName: String) = false
            override suspend fun setText(node: DistilledNode, packageName: String, text: String) =
                false
            override suspend fun stepPicker(
                node: DistilledNode,
                packageName: String,
                forward: Boolean,
            ) = false
            override suspend fun scroll(packageName: String, down: Boolean) = false
            override suspend fun back() = true
            override suspend fun settle(ms: Long, ticking: Boolean) = Unit
            override suspend fun setAlarm(
                packageName: String,
                hour: Int,
                minute: Int,
                label: String,
            ) = false
            override suspend fun setTimer(packageName: String, seconds: Int, label: String) = false
            override suspend fun openUrl(packageName: String, url: String) = false
            override fun nowMs() = 0L
            override fun localMinutes() = 600
        }
        val media = FakeMediaCleanupDevice(pkg).apply {
            sessions += MediaSessionInfo(
                MediaSessionId(pkg, "1"),
                playing = true,
                title = "clip.mp4",
            )
            musicActive = true
            appNodes = nodes
        }
        val ledger = ScenarioArtifactLedger()
        ledger.put(ScenarioArtifact(ScenarioArtifactKind.MEDIA, pkg, "media", 1L, verified = true))
        val def = BuiltinScenarioPacks.byId("local_video.notification_controls")!!
        val item = ScenarioQueueBuilder.QueueItem(Scenario(def, true), pkg, "VLC", "local_video")
        val result = BuiltinScenarioExecutor(
            device,
            media = media,
            profile = DeviceRomProfile.VERIFIED,
        )
            .execute(item, ScenarioBatchSession.RunContext(ledger, { false }, true))
        assertFalse(result.error == "already_in_use")
    }
}
