package ru.vox.assistant.data.scenarios

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.assistant.data.scenarios.ScenarioScreenVerifiers as V
import ru.vox.assistant.data.scenarios.ScenarioScreenVerifiers.ClockTab
import ru.vox.assistant.data.scenarios.ScenarioScreenVerifiers.RunState
import ru.vox.assistant.data.scenarios.profile.BaseClockStrategy
import ru.vox.assistant.data.scenarios.profile.DeviceRomProfile
import ru.vox.core.data.scenarios.ScenarioLeftoverKinds

class ClockScenarioVerifierFixturesTest {

    private val label = BuiltinScenarioPacks.VOX_TEST_LABEL

    private fun fixture(): FakeClockDevice = FakeClockDevice().apply {
        alarms += FakeClockDevice.Alarm(10 * 60 + 30, label, true)
    }

    @Test
    fun cleanup_preservesLongerUserLabel() = runTest {
        val personal = FakeClockDevice.Alarm(630, "$label микрофона", true)
        val device = FakeClockDevice().apply { alarms += personal }
        assertTrue(V.alarmCards(device.nodes(), label).isEmpty())
        assertTrue(V.alarmMatches(device.nodes(), "10:30", label).isEmpty())
        BuiltinScenarioExecutor(
            device,
        ).execute(item("clocks.alarm.create", device), confirmed(ScenarioArtifactKind.ALARM))
        assertTrue(personal in device.alarms)
    }

    @Test
    fun cleanup_refusesAmbiguousAlarms() = runTest {
        val device = fixture().apply { alarms += FakeClockDevice.Alarm(680, label, true) }
        BuiltinScenarioExecutor(
            device,
        ).execute(item("clocks.alarm.create", device), confirmed(ScenarioArtifactKind.ALARM))
        assertEquals(2, device.alarms.count { it.label == label })
    }

    @Test
    fun failedCityPress_createsNoCleanupRecord() = runTest {
        val device = FakeClockDevice().apply { rejectCityClick = true }
        val store = InMemoryScenarioLeftoverStore()
        val context = confirmed(ScenarioArtifactKind.WORLD_CITY)
        val result = BuiltinScenarioExecutor(device, leftovers = store)
            .execute(item("clocks.worldclock.add_city", device), context)
        assertEquals("click_failed", result.error)
        assertTrue(
            runBlocking {
                store.list(device.pkg, ScenarioLeftoverKinds.WORLD_CITY)
            }.isEmpty(),
        )
        assertEquals(null, context.artifacts.get(device.pkg, ScenarioArtifactKind.WORLD_CITY))
    }

    @Test
    fun stopwatchDiagnostics_omitShortPersonalDescriptions() {
        val button = fixture().nodes().first().copy(clickable = true, text = "Мария", desc = "Анна")
        val line = BaseClockStrategy.candidateLines(listOf(button)).single()
        assertTrue(line.contains("size="))
        assertFalse(line.contains("Анна") || line.contains("Мария"))
    }

    @Test
    fun alarmVerifier_matchesOnlyLabelledRow() {
        val nodes = fixture().nodes()
        assertTrue(V.verifyAlarm(nodes, "10:30", label, true).passed)
        assertEquals("alarm_state_mismatch", V.verifyAlarm(nodes, "10:30", label, false).detail)
        assertEquals("alarm_not_found", V.verifyAlarm(nodes, "07:00", label, true).detail)
    }

    @Test
    fun alarmVerifier_flagsDuplicates() {
        val device = fixture().apply { alarms += FakeClockDevice.Alarm(10 * 60 + 30, label, true) }
        assertEquals("alarm_ambiguous", V.verifyAlarm(device.nodes(), "10:30", label, true).detail)
    }

    @Test
    fun freeAlarmTime_skipsTakenTimes() {
        assertEquals(10 * 60 + 31, V.freeAlarmTime(10 * 60 + 30, setOf("10:30")))
        assertEquals("00:10", V.formatTime(24 * 60 + 10))
    }

    @Test
    fun clockTabsAndRunStates() {
        val device = FakeClockDevice()
        for (tab in ClockTab.entries) assertTrue(V.clockTab(device.nodes(), tab) != null)
        device.tab = "Секундомер"
        assertEquals(RunState.IDLE, V.runState(device.nodes()))
        device.stopwatch = "running"
        assertTrue(V.verifyRunning(device.nodes(), true).passed)
        device.stopwatch = "paused"
        assertEquals(RunState.PAUSED, V.runState(device.nodes()))
    }

    @Test
    fun worldCityVerifier() {
        val device = FakeClockDevice().apply { tab = "Мировые часы" }
        assertFalse(V.verifyCity(device.nodes(), "Токио", true).passed)
        device.cities += "Токио"
        assertTrue(V.verifyCity(device.nodes(), "Tokyo", true).passed)
    }

    private fun item(id: String, device: FakeClockDevice): ScenarioQueueBuilder.QueueItem {
        val def = BuiltinScenarioPacks.byId(id)!!
        return ScenarioQueueBuilder.QueueItem(Scenario(def, true), device.pkg, "Часы", "clocks")
    }

    private fun ctx(
        cleanup: Boolean = false,
        ledger: ScenarioArtifactLedger = ScenarioArtifactLedger(),
    ) = ScenarioBatchSession.RunContext(ledger, { false }, true, cleanup)

    @Test
    fun fullClockPack_passesAndLeavesUserDataIntact() = runTest {
        val device = FakeClockDevice()
        val before = device.alarms.map { it.copy() }
        val executor = BuiltinScenarioExecutor(device)
        val context = ctx()
        for (def in BuiltinScenarioPacks.clocks()) {
            val result = executor.execute(item(def.id, device), context)
            assertEquals("${def.id}: ${result.error}", ScenarioRunStatus.PASSED, result.status)
            assertEquals(def.steps.map { it.id }, result.steps.map { it.stepId })
        }
        assertEquals(before, device.alarms)
        assertEquals(listOf("Лондон"), device.cities)
        assertEquals("idle", device.timer)
        assertEquals("idle", device.stopwatch)
    }

    @Test
    fun xiaomiClock_usesFabAndTimerPickers_withTapFallback() = runTest {
        val device = FakeClockDevice().apply {
            tab = "Мировые часы"
            tabsNeedTap = true
        }
        val executor = BuiltinScenarioExecutor(device)
        val context = ctx()
        for (id in listOf("clocks.alarm.create", "clocks.timer.start", "clocks.stopwatch.start")) {
            val result = executor.execute(item(id, device), context)
            assertEquals("$id: ${result.error}", ScenarioRunStatus.PASSED, result.status)
        }
        assertEquals(0, device.intents)
        assertTrue("+" in device.pressed)
        assertTrue(device.timerMinutes > 0)
        assertEquals("running", device.timer)
        assertEquals("running", device.stopwatch)
    }

    @Test
    fun delete_withoutRunArtifactIsSkipped() = runTest {
        val device = fixture()
        val result = BuiltinScenarioExecutor(
            device,
        ).execute(item("clocks.alarm.delete", device), ctx())
        assertEquals(ScenarioRunStatus.SKIPPED, result.status)
        assertEquals(3, device.alarms.size)
    }

    @Test
    fun create_skipsWhenLabelAlreadyExists() = runTest {
        val device = fixture()
        val context = ctx()
        val result = BuiltinScenarioExecutor(
            device,
        ).execute(item("clocks.alarm.create", device), context)
        assertEquals("artifact_already_exists", result.error)
        assertTrue(context.artifacts.all().isEmpty())
    }

    @Test
    fun delete_skipsWhenEditorDoesNotShowLabel() = runTest {
        val device = FakeClockDevice()
        val executor = BuiltinScenarioExecutor(device, profile = DeviceRomProfile.EMPTY)
        val context = ctx()
        executor.execute(item("clocks.alarm.create", device), context)
        device.hideEditorLabel = true
        val result = executor.execute(item("clocks.alarm.delete", device), context)
        assertEquals("artifact_unidentified", result.error)
        assertEquals(3, device.alarms.size)
        assertFalse(device.pressed.contains("Удалить"))
    }

    @Test
    fun missingWorldClock_isUnsupported() = runTest {
        val device = FakeClockDevice().apply { tabs = listOf("Будильник", "Таймер") }
        val result = BuiltinScenarioExecutor(
            device,
        ).execute(item("clocks.worldclock.add_city", device), ctx())
        assertEquals(ScenarioRunStatus.UNSUPPORTED, result.status)
    }

    @Test
    fun runningTimer_isLeftAlone() = runTest {
        val device = FakeClockDevice().apply { timer = "running" }
        val result = BuiltinScenarioExecutor(
            device,
        ).execute(item("clocks.timer.start", device), ctx())
        assertEquals("already_in_use", result.error)
        assertEquals("running", device.timer)
    }

    @Test
    fun hyperOs_alarmDelete_usesSelectionMode() = runTest {
        val device = FakeClockDevice()
        val executor = BuiltinScenarioExecutor(device)
        val context = ctx()
        executor.execute(item("clocks.alarm.create", device), context)
        val before = device.alarms.size
        val result = executor.execute(item("clocks.alarm.delete", device), context)
        assertEquals(ScenarioRunStatus.PASSED, result.status)
        assertEquals(before - 1, device.alarms.size)
        assertTrue(device.alarms.none { it.label == label })
    }

    @Test
    fun selectionDelete_failsOnWrongSelection() = runTest {
        val device = FakeClockDevice()
        val executor = BuiltinScenarioExecutor(device)
        val context = ctx()
        executor.execute(item("clocks.alarm.create", device), context)
        device.corruptSelection = true
        val result = executor.execute(item("clocks.alarm.delete", device), context)
        assertEquals(ScenarioRunStatus.FAILED, result.status)
        assertEquals("selection_incorrect", result.error)
        assertEquals(3, device.alarms.size)
        assertTrue("✕" in device.pressed)
        assertFalse("Удалить" in device.pressed)
    }

    @Test
    fun selectionDelete_fallsBackToGesture() = runTest {
        val device = FakeClockDevice().apply { longClickIgnored = true }
        val executor = BuiltinScenarioExecutor(device)
        val context = ctx()
        executor.execute(item("clocks.alarm.create", device), context)
        val cleanup = ctx(cleanup = true, ledger = context.artifacts)
        val result = executor.execute(item("clocks.alarm.delete", device), cleanup)
        assertEquals(result.error, ScenarioRunStatus.PASSED, result.status)
        assertEquals(1, device.gestures)
        assertEquals(2, device.alarms.size)
    }

    @Test
    fun edit_findsCardByLabelWhenEditorHidesLabel() = runTest {
        val device = FakeClockDevice()
        val executor = BuiltinScenarioExecutor(device)
        val context = ctx()
        executor.execute(item("clocks.alarm.create", device), context)
        device.hideEditorLabel = true
        val result = executor.execute(item("clocks.alarm.edit", device), context)
        assertEquals(result.error, ScenarioRunStatus.PASSED, result.status)
    }

    private fun confirmed(vararg kinds: ScenarioArtifactKind) =
        ScenarioBatchSession.RunContext(ScenarioArtifactLedger(), {
            false
        }, true, confirmedKinds = kinds.toSet())

    @Test
    fun staleTestAlarm_isRemovedAtPackStart() = runTest {
        val device = fixture()
        val result = BuiltinScenarioExecutor(device)
            .execute(item("clocks.alarm.create", device), confirmed(ScenarioArtifactKind.ALARM))
        assertEquals(result.error, ScenarioRunStatus.PASSED, result.status)
        assertEquals(1, device.alarms.count { it.label == label })
        assertTrue(device.alarms.any { it.label == "Работа" })
    }

    @Test
    fun timerRunning_withoutPauseLabel_verifiesAndCleansUp() = runTest {
        val device = FakeClockDevice().apply { timerUnlabeledRunning = true }
        val executor = BuiltinScenarioExecutor(device)
        val context = ctx()
        val start = executor.execute(item("clocks.timer.start", device), context)
        assertEquals(start.error, ScenarioRunStatus.PASSED, start.status)
        assertEquals("running", device.timer)
        val stop = executor.execute(item("clocks.timer.stop", device), ctx(true, context.artifacts))
        assertEquals(stop.error, ScenarioRunStatus.PASSED, stop.status)
        assertEquals("idle", device.timer)
    }

    @Test
    fun failedTimerVerification_keepsArtifactForCleanup() = runTest {
        val device = FakeClockDevice().apply { timerHidden = true }
        val executor = BuiltinScenarioExecutor(device)
        val context = ctx()
        val start = executor.execute(item("clocks.timer.start", device), context)
        assertEquals(ScenarioRunStatus.FAILED, start.status)
        assertTrue(context.artifacts.get(device.pkg, ScenarioArtifactKind.TIMER) != null)
        device.timerHidden = false
        val stop = executor.execute(item("clocks.timer.stop", device), ctx(true, context.artifacts))
        assertEquals(stop.error, ScenarioRunStatus.PASSED, stop.status)
        assertEquals("idle", device.timer)
    }

    @Test
    fun stopwatch_roundStartButton() = runTest {
        val device = FakeClockDevice().apply { stopwatchRoundStart = true }
        val executor = BuiltinScenarioExecutor(device)
        val context = ctx()
        val result = executor.execute(item("clocks.stopwatch.start", device), context)
        assertEquals(result.error, ScenarioRunStatus.PASSED, result.status)
        assertEquals("running", device.stopwatch)
        val stop = executor.execute(
            item("clocks.stopwatch.stop", device),
            ctx(true, context.artifacts),
        )
        assertEquals(stop.error, ScenarioRunStatus.PASSED, stop.status)
        assertEquals("idle", device.stopwatch)
    }

    @Test
    fun userCity_isKeptAndAnotherCityIsUsed() = runTest {
        val device = FakeClockDevice().apply { cities += "Токио" }
        val store = InMemoryScenarioLeftoverStore()
        val executor = BuiltinScenarioExecutor(device, leftovers = store)
        val context = confirmed(ScenarioArtifactKind.WORLD_CITY)
        val add = executor.execute(item("clocks.worldclock.add_city", device), context)
        assertEquals(add.error, ScenarioRunStatus.PASSED, add.status)
        assertEquals(
            listOf("Сеул"),
            runBlocking {
                store.list(device.pkg, ScenarioLeftoverKinds.WORLD_CITY)
            },
        )
        val remove = executor.execute(
            item("clocks.worldclock.remove_city", device),
            ctx(true, context.artifacts),
        )
        assertEquals(remove.error, ScenarioRunStatus.PASSED, remove.status)
        assertEquals(listOf("Лондон", "Токио"), device.cities)
        assertTrue(
            runBlocking {
                store.list(device.pkg, ScenarioLeftoverKinds.WORLD_CITY)
            }.isEmpty(),
        )
    }

    @Test
    fun leftoverCity_isRemovedAtPackStart() = runTest {
        val device = FakeClockDevice().apply { cities += "Токио" }
        val store = InMemoryScenarioLeftoverStore()
        runBlocking { store.put(device.pkg, ScenarioLeftoverKinds.WORLD_CITY, "Токио", 1L) }
        val executor = BuiltinScenarioExecutor(device, leftovers = store)
        val context = confirmed(ScenarioArtifactKind.WORLD_CITY)
        val add = executor.execute(item("clocks.worldclock.add_city", device), context)
        assertEquals(add.error, ScenarioRunStatus.PASSED, add.status)
        assertEquals(
            "Токио",
            context.artifacts.get(device.pkg, ScenarioArtifactKind.WORLD_CITY)?.label,
        )
        assertEquals(listOf("Лондон", "Токио"), device.cities)
    }

    @Test
    fun cleanup_findsUnlabelledAlarmByDiff() = runTest {
        val device = FakeClockDevice()
        val before = V.alarmFingerprints(device.nodes())
        val minutes = device.localMinutes() + BuiltinScenarioPacks.ALARM_OFFSET_MINUTES
        val time = V.formatTime(minutes)
        device.alarms += FakeClockDevice.Alarm(minutes, "", true)
        val ledger = ScenarioArtifactLedger()
        ledger.put(
            ScenarioArtifact(
                ScenarioArtifactKind.ALARM,
                device.pkg,
                label,
                1L,
                timeHhMm = time,
                preCreateKeys = before,
            ),
        )
        val result = BuiltinScenarioExecutor(device)
            .execute(item("clocks.alarm.delete", device), ctx(cleanup = true, ledger))
        assertEquals(result.error, ScenarioRunStatus.PASSED, result.status)
        assertTrue(device.alarms.none { it.minutes == minutes && it.label.isEmpty() })
        assertTrue(device.alarms.any { it.label == "Работа" })
    }

    @Test
    fun cleanup_ambiguousDiffDeletesNothing() = runTest {
        val device = FakeClockDevice()
        val before = V.alarmFingerprints(device.nodes())
        val minutes = device.localMinutes() + BuiltinScenarioPacks.ALARM_OFFSET_MINUTES
        val time = V.formatTime(minutes)
        device.alarms += FakeClockDevice.Alarm(minutes, "", true)
        device.alarms += FakeClockDevice.Alarm(minutes, "другой", true)
        val ledger = ScenarioArtifactLedger()
        ledger.put(
            ScenarioArtifact(
                ScenarioArtifactKind.ALARM,
                device.pkg,
                label,
                1L,
                timeHhMm = time,
                preCreateKeys = before,
            ),
        )
        val beforeAlarms = device.alarms.map { it.copy() }
        val result = BuiltinScenarioExecutor(device)
            .execute(item("clocks.alarm.delete", device), ctx(cleanup = true, ledger))
        assertEquals(ScenarioRunStatus.FAILED, result.status)
        assertEquals("alarm_enabled", result.leftover)
        assertEquals(beforeAlarms, device.alarms)
    }

    @Test
    fun cleanup_ambiguousAfterDeleteFailure_doesNotToggleEitherAlarm() = runTest {
        val device = FakeClockDevice().apply {
            blockSelectionDelete = true
            duplicateOnDelete = true
        }
        val executor = BuiltinScenarioExecutor(device)
        val context = ctx()
        assertEquals(
            ScenarioRunStatus.PASSED,
            executor.execute(item("clocks.alarm.create", device), context).status,
        )
        val result = executor.execute(
            item("clocks.alarm.delete", device),
            ctx(true, context.artifacts),
        )
        assertEquals("alarm_enabled", result.leftover)
        assertEquals(2, device.alarms.count { it.label == label && it.on })
    }

    @Test
    fun cleanup_disableFallback_reportsAlarmDisabled() = runTest {
        val device = FakeClockDevice().apply { blockSelectionDelete = true }
        val executor = BuiltinScenarioExecutor(device)
        val context = ctx()
        assertEquals(
            ScenarioRunStatus.PASSED,
            executor.execute(item("clocks.alarm.create", device), context).status,
        )
        val created = device.alarms.single { it.label == label }
        assertTrue(created.on)
        val result = executor.execute(
            item("clocks.alarm.delete", device),
            ctx(true, context.artifacts),
        )
        assertEquals(ScenarioRunStatus.FAILED, result.status)
        assertEquals("alarm_disabled", result.leftover)
        assertTrue(device.alarms.any { it.label == label && !it.on })
    }

    @Test
    fun pausedTimerWithOtmenit_isNotIdleUntilCancelled() {
        val device = FakeClockDevice().apply {
            tab = "Таймер"
            timer = "paused"
            cancelUsesOtmenit = true
        }
        assertEquals(RunState.PAUSED, V.runState(device.nodes()))
        assertFalse(V.verifyRunning(device.nodes(), false).passed)
    }

    @Test
    fun timerStop_cancelsOtmenitAndReachesIdle() = runTest {
        val device = FakeClockDevice().apply { cancelUsesOtmenit = true }
        val executor = BuiltinScenarioExecutor(device)
        val context = ctx()
        assertEquals(
            ScenarioRunStatus.PASSED,
            executor.execute(item("clocks.timer.start", device), context).status,
        )
        val stop = executor.execute(item("clocks.timer.stop", device), ctx(true, context.artifacts))
        assertEquals(stop.error, ScenarioRunStatus.PASSED, stop.status)
        assertEquals("idle", device.timer)
        assertEquals("clock_idle", stop.verifierDetail)
    }

    @Test
    fun stopwatchStop_resetsToZero() = runTest {
        val device = FakeClockDevice()
        val executor = BuiltinScenarioExecutor(device)
        val context = ctx()
        assertEquals(
            ScenarioRunStatus.PASSED,
            executor.execute(item("clocks.stopwatch.start", device), context).status,
        )
        val stop = executor.execute(
            item("clocks.stopwatch.stop", device),
            ctx(true, context.artifacts),
        )
        assertEquals(stop.error, ScenarioRunStatus.PASSED, stop.status)
        assertEquals("idle", device.stopwatch)
    }

    @Test
    fun cityRemovedInSameRun() = runTest {
        val device = FakeClockDevice()
        val store = InMemoryScenarioLeftoverStore()
        val executor = BuiltinScenarioExecutor(device, leftovers = store)
        val context = confirmed(ScenarioArtifactKind.WORLD_CITY)
        val add = executor.execute(item("clocks.worldclock.add_city", device), context)
        assertEquals(add.error, ScenarioRunStatus.PASSED, add.status)
        val city = context.artifacts.get(device.pkg, ScenarioArtifactKind.WORLD_CITY)!!.label
        assertTrue(city in device.cities)
        val remove = executor.execute(
            item("clocks.worldclock.remove_city", device),
            ctx(true, context.artifacts),
        )
        assertEquals(remove.error, ScenarioRunStatus.PASSED, remove.status)
        assertFalse(city in device.cities)
        assertTrue(
            runBlocking {
                store.list(device.pkg, ScenarioLeftoverKinds.WORLD_CITY)
            }.isEmpty(),
        )
    }
}
