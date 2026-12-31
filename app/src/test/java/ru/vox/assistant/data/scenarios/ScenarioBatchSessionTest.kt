package ru.vox.assistant.data.scenarios

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.assistant.data.mediacleanup.FakeMediaCleanupDevice
import ru.vox.assistant.data.mediacleanup.MediaCleanupRunner
import ru.vox.assistant.data.mediacleanup.MediaSessionId
import ru.vox.assistant.data.mediacleanup.MediaSessionInfo
import ru.vox.assistant.data.mediacleanup.MediaShadeFixtures

@OptIn(ExperimentalCoroutinesApi::class)
class ScenarioBatchSessionTest {

    private fun item(id: String, pkg: String = "com.android.deskclock"): ScenarioQueueBuilder.QueueItem {
        val def = BuiltinScenarioPacks.byId(id)!!
        return ScenarioQueueBuilder.QueueItem(Scenario(def, true), pkg, "App", def.categoryId)
    }

    private fun result(q: ScenarioQueueBuilder.QueueItem, status: ScenarioRunStatus) =
        ScenarioResult(q.scenario.id, q.categoryId, q.packageName, q.appLabel, status)

    private fun createAlarm(q: ScenarioQueueBuilder.QueueItem, ctx: ScenarioBatchSession.RunContext) {
        ctx.artifacts.put(ScenarioArtifact(ScenarioArtifactKind.ALARM, q.packageName, "Vox тест", 1L, "10:30"))
    }

    private var overlayHidden = 0
    private var homes = 0
    private var closer: MediaCleanupRunner? = null

    private fun session(
        scope: TestScope,
        items: List<ScenarioQueueBuilder.QueueItem>,
        execute: suspend (ScenarioQueueBuilder.QueueItem, ScenarioBatchSession.RunContext) -> ScenarioResult,
    ): ScenarioBatchSession {
        val dispatcher = UnconfinedTestDispatcher(scope.testScheduler)
        return ScenarioBatchSession(
            scope = scope,
            buildQueue = { ScenarioQueueBuilder.Result(items, emptyList(), 1L) },
            executeScenario = execute,
            writeSummaryFile = { null },
            goHome = { homes++ },
            hideOverlay = { overlayHidden++ },
            launchDispatcher = dispatcher,
            workDispatcher = dispatcher,
            betweenDelayMs = 0L,
            mediaCleanup = closer,
        )
    }

    @Test
    fun pass_recordsPassedAndHidesOverlay() = runTest {
        val s = session(this, listOf(item("browser.open_and_read_title"))) { q, _ ->
            result(q, ScenarioRunStatus.PASSED)
        }
        assertTrue(s.start())
        advanceUntilIdle()
        assertEquals(ScenarioBatchStatus.COMPLETED, s.state.value.batchStatus)
        assertEquals(ScenarioRunStatus.PASSED, s.state.value.results.single().status)
        assertTrue(overlayHidden > 0)
    }

    @Test
    fun prerequisiteFailed_skipsDependentScenario() = runTest {
        val start = item("clocks.timer.start")
        val stop = item("clocks.timer.stop")
        val s = session(this, listOf(start, stop)) { q, _ ->
            if (q.scenario.id == "clocks.timer.start") {
                result(q, ScenarioRunStatus.FAILED).copy(error = "click_failed")
            } else {
                // Must not be invoked with PASSED — prerequisite gate skips first.
                result(q, ScenarioRunStatus.PASSED).copy(verifierDetail = "clock_idle")
            }
        }
        assertTrue(s.start())
        advanceUntilIdle()
        val results = s.state.value.results
        assertEquals(2, results.size)
        assertEquals(ScenarioRunStatus.FAILED, results[0].status)
        assertEquals(ScenarioRunStatus.SKIPPED, results[1].status)
        assertEquals(ScenarioBatchSession.PREREQUISITE_FAILED, results[1].error)
    }

    @Test
    fun appClose_runsOncePerGroupAfterArtifactCleanup() = runTest {
        val device = FakeMediaCleanupDevice("com.android.deskclock")
        closer = MediaCleanupRunner(device)
        val s = session(this, listOf(item("clocks.alarm.create"), item("clocks.timer.start"))) { q, ctx ->
            assertTrue("app must stay open during the group", device.recentsPackages.isNotEmpty())
            if (q.scenario.id == "clocks.alarm.create") createAlarm(q, ctx)
            result(q, ScenarioRunStatus.PASSED)
        }
        s.start(userConfirmedDeletes = true)
        advanceUntilIdle()
        assertEquals(1, device.kills)
        assertTrue(device.recentsPackages.isEmpty())
        for (r in s.state.value.results) {
            assertEquals("yes", r.appClosed)
            assertEquals("recents_dismiss", r.closedVia)
        }
    }

    @Test
    fun appCloseFailure_marksBatchWithErrors() = runTest {
        val device = FakeMediaCleanupDevice("com.android.deskclock").apply { recentsStuck = true }
        closer = MediaCleanupRunner(device)
        val s = session(this, listOf(item("clocks.timer.start"))) { q, _ -> result(q, ScenarioRunStatus.PASSED) }
        s.start()
        advanceUntilIdle()
        val r = s.state.value.results.single()
        assertEquals("no", r.appClosed)
        assertEquals("none", r.closedVia)
        assertTrue(r.cleanupDetail.orEmpty().startsWith("dismiss_failed"))
        assertEquals(listOf("com.android.deskclock"), s.state.value.summary!!.appsLeftOpen)
        assertEquals(ScenarioBatchStatus.COMPLETED_WITH_ERRORS, s.state.value.batchStatus)
    }

    @Test
    fun unverifiedClose_listedEvenWhenSweepFindsNoCard() = runTest {
        val gmail = "com.google.android.gm"
        val device = FakeMediaCleanupDevice(gmail).apply {
            recentsPackages.clear()
            recentsPackages += ownPackage
            processRunning = null
        }
        closer = MediaCleanupRunner(device)
        val s = session(this, listOf(item("calls.open_search_nocall", gmail))) { q, _ ->
            result(q, ScenarioRunStatus.PASSED)
        }
        s.start()
        advanceUntilIdle()
        val r = s.state.value.results.single()
        assertEquals("no", r.appClosed)
        assertTrue(r.cleanupDetail.orEmpty().contains("not_in_recents_unverified"))
        assertEquals(listOf(gmail), s.state.value.summary!!.appsLeftOpen)
        assertEquals(ScenarioBatchStatus.COMPLETED_WITH_ERRORS, s.state.value.batchStatus)
    }

    @Test
    fun verifiedAbsent_processDead_isNotInRecents() = runTest {
        val gmail = "com.google.android.gm"
        val device = FakeMediaCleanupDevice(gmail).apply {
            recentsPackages.clear()
            recentsPackages += ownPackage
            processRunning = false
        }
        closer = MediaCleanupRunner(device)
        val s = session(this, listOf(item("calls.open_search_nocall", gmail))) { q, _ ->
            result(q, ScenarioRunStatus.PASSED)
        }
        s.start()
        advanceUntilIdle()
        val r = s.state.value.results.single()
        assertEquals("yes", r.appClosed)
        assertEquals("not_in_recents", r.closedVia)
        assertTrue(r.cleanupDetail.orEmpty().contains("not_in_recents"))
        assertTrue(s.state.value.summary!!.appsLeftOpen.isEmpty())
    }

    @Test
    fun unverifiedClose_listedWhenCardMissingButWindowRemains() = runTest {
        val gmail = "com.google.android.gm"
        val device = FakeMediaCleanupDevice(gmail).apply {
            recentsPackages.clear()
            recentsPackages += ownPackage
            processRunning = null
            windows += ru.vox.assistant.data.mediacleanup.MediaWindowInfo(
                gmail, isPip = false, isFloating = true,
            )
        }
        closer = MediaCleanupRunner(device)
        val s = session(this, listOf(item("calls.open_search_nocall", gmail))) { q, _ ->
            result(q, ScenarioRunStatus.PASSED)
        }
        s.start()
        advanceUntilIdle()
        val r = s.state.value.results.single()
        assertEquals("no", r.appClosed)
        assertTrue(r.cleanupDetail.orEmpty().contains("not_in_recents_unverified"))
        assertEquals(listOf(gmail), s.state.value.summary!!.appsLeftOpen)
        assertEquals(ScenarioBatchStatus.COMPLETED_WITH_ERRORS, s.state.value.batchStatus)
    }

    @Test
    fun skippedDependent_stillCleansLeftoverArtifact() = runTest {
        val seen = mutableListOf<Boolean>()
        val s = session(this, listOf(item("clocks.alarm.create"), item("clocks.alarm.delete"))) { q, ctx ->
            if (q.scenario.id == "clocks.alarm.create") {
                createAlarm(q, ctx)
                result(q, ScenarioRunStatus.FAILED)
            } else {
                seen += ctx.isCleanup
                result(q, ScenarioRunStatus.PASSED)
            }
        }
        s.start(userConfirmedDeletes = true)
        advanceUntilIdle()
        assertEquals(listOf(true), seen)
        assertEquals(ScenarioCleanupStatus.PASSED, s.state.value.results[0].cleanupStatus)
    }

    @Test
    fun lateVideoAfterFailedPlay_cleanupPauses_nextNotAlreadyInUse() = runTest {
        val vlc = "org.videolan.vlc"
        val device = FakeMediaCleanupDevice(vlc).apply {
            sessionAccess = false
            // Foreign app already playing — must never be paused.
            foreignNodes = MediaShadeFixtures.youtubeShade(playing = true)
            lateOwnPlaybackAfterSettles = 1
            lateOwnNodes = MediaShadeFixtures.vlcPipPlayer()
            lateOwnSession = MediaSessionInfo(
                MediaSessionId(vlc, "late"),
                playing = true,
                title = "clip.mp4",
            )
        }
        closer = MediaCleanupRunner(device)
        val play = item("local_video.play_pause_next", vlc)
        val notif = item("local_video.notification_controls", vlc)
        var sawAlreadyInUse = false
        val s = session(this, listOf(play, notif)) { q, ctx ->
            when (q.scenario.id) {
                "local_video.play_pause_next" -> {
                    ctx.claimMediaPackage(vlc)
                    ctx.artifacts.put(
                        ScenarioArtifact(ScenarioArtifactKind.MEDIA, vlc, "media", 1L),
                    )
                    // Fail before playback is visible — cleanup must still catch late start.
                    result(q, ScenarioRunStatus.FAILED).copy(error = "media_not_playing")
                }
                "local_video.pause" -> {
                    ctx.artifacts.remove(vlc, ScenarioArtifactKind.MEDIA)
                    result(q, ScenarioRunStatus.PASSED)
                }
                "local_video.notification_controls" -> {
                    assertTrue(ctx.batchOwnsMediaPackage(vlc))
                    if (!ctx.batchOwnsMediaPackage(vlc)) sawAlreadyInUse = true
                    result(q, ScenarioRunStatus.PASSED)
                }
                else -> result(q, ScenarioRunStatus.PASSED)
            }
        }
        s.start()
        advanceUntilIdle()
        assertFalse(sawAlreadyInUse)
        assertTrue("late VLC playback must be paused", device.a11yPauses > 0 || device.pausedSessions.isNotEmpty())
        assertTrue(device.sessions.none { it.id.packageName == vlc && it.playing })
        // Foreign YouTube pause control must not have been clicked.
        assertTrue(device.clicks.none { it.contains("YouTube", ignoreCase = true) })
        assertEquals(ScenarioRunStatus.FAILED, s.state.value.results[0].status)
        assertFalse(s.state.value.results.getOrNull(1)?.error == "already_in_use")
    }

    @Test
    fun fail_continuesAndGoesHomeBetweenApps() = runTest {
        val s = session(
            this,
            listOf(item("browser.open_and_read_title", "a.browser"), item("calendar.open_today", "b.cal")),
        ) { q, _ ->
            result(q, if (q.packageName == "a.browser") ScenarioRunStatus.FAILED else ScenarioRunStatus.PASSED)
        }
        s.start()
        advanceUntilIdle()
        assertEquals(ScenarioBatchStatus.COMPLETED_WITH_ERRORS, s.state.value.batchStatus)
        assertEquals(2, s.state.value.results.size)
        assertEquals(1, homes)
    }

    @Test
    fun cleanup_runsAfterFailure() = runTest {
        val seen = mutableListOf<String>()
        val s = session(this, listOf(item("clocks.alarm.create"))) { q, ctx ->
            seen += q.scenario.id
            if (q.scenario.id == "clocks.alarm.create") {
                createAlarm(q, ctx)
                result(q, ScenarioRunStatus.FAILED)
            } else {
                assertTrue(ctx.isCleanup)
                result(q, ScenarioRunStatus.PASSED)
            }
        }
        s.start(userConfirmedDeletes = true)
        advanceUntilIdle()
        assertEquals(listOf("clocks.alarm.create", "clocks.alarm.delete"), seen)
        assertEquals(ScenarioCleanupStatus.PASSED, s.state.value.results.single().cleanupStatus)
    }

    @Test
    fun cleanup_waitsForDependentStepsAndRunsOnce() = runTest {
        val seen = mutableListOf<String>()
        val ids = listOf("clocks.alarm.create", "clocks.alarm.edit", "clocks.alarm.delete")
        val s = session(this, ids.map { item(it) }) { q, ctx ->
            seen += q.scenario.id
            if (q.scenario.id == "clocks.alarm.create") createAlarm(q, ctx)
            result(q, ScenarioRunStatus.PASSED)
        }
        s.start(userConfirmedDeletes = true)
        advanceUntilIdle()
        assertEquals(ids, seen)
        assertEquals(ScenarioCleanupStatus.PASSED, s.state.value.results.first().cleanupStatus)
    }

    @Test
    fun stop_cancelsImmediatelyAndStillCleansUp() = runTest {
        val seen = mutableListOf<String>()
        val s = session(
            this,
            listOf(item("clocks.alarm.create"), item("clocks.alarm.edit"), item("browser.open_and_read_title")),
        ) { q, ctx ->
            seen += q.scenario.id
            when (q.scenario.id) {
                "clocks.alarm.create" -> createAlarm(q, ctx)
                "clocks.alarm.edit" -> awaitCancellation()
                "clocks.alarm.delete" -> assertFalse(ctx.isStopRequested())
            }
            result(q, ScenarioRunStatus.PASSED)
        }
        s.start(userConfirmedDeletes = true)
        runCurrent()
        assertTrue(s.isRunning())
        s.stop("overlay_stop")
        advanceUntilIdle()
        assertFalse(s.isRunning())
        assertEquals(ScenarioBatchStatus.CANCELLED, s.state.value.batchStatus)
        assertEquals(listOf("clocks.alarm.create", "clocks.alarm.edit", "clocks.alarm.delete"), seen)
        assertEquals(ScenarioRunStatus.SKIPPED, s.state.value.results[1].status)
        assertEquals(ScenarioCleanupStatus.PASSED, s.state.value.results[0].cleanupStatus)
    }

    @Test
    fun stop_runsFinalClockCheckWhenPrimaryCleanupFails() = runTest {
        var deleteAttempts = 0
        val s = session(this, listOf(item("clocks.alarm.create"))) { q, ctx ->
            when (q.scenario.id) {
                "clocks.alarm.create" -> {
                    createAlarm(q, ctx)
                    // Stay running until Stop so final cleanup runs under overlay_stop.
                    if (deleteAttempts == 0) awaitCancellation()
                    result(q, ScenarioRunStatus.PASSED)
                }
                "clocks.alarm.delete" -> {
                    deleteAttempts++
                    if (deleteAttempts == 1) {
                        result(q, ScenarioRunStatus.FAILED).copy(leftover = "alarm", error = "alarm_enabled")
                    } else {
                        ctx.artifacts.remove(q.packageName, ScenarioArtifactKind.ALARM)
                        result(q, ScenarioRunStatus.PASSED)
                    }
                }
                else -> result(q, ScenarioRunStatus.PASSED)
            }
        }
        s.start(userConfirmedDeletes = true)
        runCurrent()
        assertTrue(s.isRunning())
        s.stop("overlay_stop")
        advanceUntilIdle()
        assertEquals("final clock check must retry after Stop", 2, deleteAttempts)
        assertEquals(emptyList<String>(), s.state.value.summary!!.clockLeftovers)
    }

    @Test
    fun failure_runsFinalClockCheckRetry() = runTest {
        var deleteAttempts = 0
        val s = session(this, listOf(item("clocks.alarm.create"))) { q, ctx ->
            when (q.scenario.id) {
                "clocks.alarm.create" -> {
                    createAlarm(q, ctx)
                    result(q, ScenarioRunStatus.FAILED).copy(error = "verify_failed")
                }
                "clocks.alarm.delete" -> {
                    deleteAttempts++
                    if (deleteAttempts == 1) {
                        // Keep the ledger artifact so finalClockCheck can retry.
                        result(q, ScenarioRunStatus.FAILED).copy(leftover = "alarm")
                    } else {
                        ctx.artifacts.remove(q.packageName, ScenarioArtifactKind.ALARM)
                        result(q, ScenarioRunStatus.PASSED)
                    }
                }
                else -> result(q, ScenarioRunStatus.PASSED)
            }
        }
        s.start(userConfirmedDeletes = true)
        advanceUntilIdle()
        assertEquals("final clock check must retry after failure", 2, deleteAttempts)
        assertEquals(emptyList<String>(), s.state.value.summary!!.clockLeftovers)
        assertEquals(null, s.state.value.results.single().leftover)
    }

    @Test
    fun userIntervention_reportsLeftover() = runTest {
        val s = session(this, listOf(item("clocks.alarm.create"))) { q, ctx ->
            createAlarm(q, ctx)
            awaitCancellation()
        }
        s.start(userConfirmedDeletes = true)
        runCurrent()
        s.stop("user_intervention")
        advanceUntilIdle()
        val r = s.state.value.results.single()
        assertEquals(ScenarioCleanupStatus.SKIPPED, r.cleanupStatus)
        assertEquals("alarm", r.leftover)
        assertTrue(s.state.value.completionBanner!!.contains("Не удалось убрать"))
    }

    @Test
    fun deleteConfirmation_requiredBeforeStart() = runTest {
        val s = session(this, listOf(item("clocks.alarm.create"))) { q, _ -> result(q, ScenarioRunStatus.PASSED) }
        assertFalse(s.start())
        assertTrue(s.state.value.pendingConfirmation != null)
        assertEquals(ScenarioBatchStatus.IDLE, s.state.value.batchStatus)
    }

    @Test
    fun agentConfirmation_isForwardedToUser() = runTest {
        var answer: Boolean? = null
        val s = session(this, listOf(item("browser.open_and_read_title"))) { q, ctx ->
            answer = ctx.askUser("Удалить?")
            result(q, ScenarioRunStatus.PASSED)
        }
        s.start()
        runCurrent()
        assertEquals("Удалить?", s.state.value.agentConfirmation)
        s.answerAgentConfirmation(true)
        advanceUntilIdle()
        assertEquals(true, answer)
    }
}
