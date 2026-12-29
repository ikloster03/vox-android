package ru.vox.assistant.data.scenarios

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.assistant.data.scenarios.ScenarioScreenVerifiers as V
import ru.vox.assistant.data.scenarios.ScenarioScreenVerifiers.ClockTab
import ru.vox.assistant.data.scenarios.ScenarioScreenVerifiers.RunState

class ClockScenarioVerifierFixturesTest {

    private val label = BuiltinScenarioPacks.VOX_TEST_LABEL

    private fun fixture(): FakeClockDevice = FakeClockDevice().apply {
        alarms += FakeClockDevice.Alarm(10 * 60 + 30, label, true)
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

    private fun ctx(cleanup: Boolean = false, ledger: ScenarioArtifactLedger = ScenarioArtifactLedger()) =
        ScenarioBatchSession.RunContext(ledger, { false }, true, cleanup)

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
        val result = BuiltinScenarioExecutor(device).execute(item("clocks.alarm.delete", device), ctx())
        assertEquals(ScenarioRunStatus.SKIPPED, result.status)
        assertEquals(3, device.alarms.size)
    }

    @Test
    fun create_skipsWhenLabelAlreadyExists() = runTest {
        val device = fixture()
        val context = ctx()
        val result = BuiltinScenarioExecutor(device).execute(item("clocks.alarm.create", device), context)
        assertEquals("artifact_already_exists", result.error)
        assertTrue(context.artifacts.all().isEmpty())
    }

    @Test
    fun delete_skipsWhenEditorDoesNotShowLabel() = runTest {
        val device = FakeClockDevice()
        val executor = BuiltinScenarioExecutor(device)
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
        val result = BuiltinScenarioExecutor(device).execute(item("clocks.worldclock.add_city", device), ctx())
        assertEquals(ScenarioRunStatus.UNSUPPORTED, result.status)
    }

    @Test
    fun runningTimer_isLeftAlone() = runTest {
        val device = FakeClockDevice().apply { timer = "running" }
        val result = BuiltinScenarioExecutor(device).execute(item("clocks.timer.start", device), ctx())
        assertEquals("already_in_use", result.error)
        assertEquals("running", device.timer)
    }
}
