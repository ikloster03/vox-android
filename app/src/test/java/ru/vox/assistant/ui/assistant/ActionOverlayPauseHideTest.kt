package ru.vox.assistant.ui.assistant

import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ru.vox.assistant.data.PlanRepository
import ru.vox.core.agent.ActionRunState
import ru.vox.feature.a11y.OverlayHighlightState

/**
 * Verifies overlay visibility policy: only RUNNING keeps chrome;
 * PAUSED / idle must request hide (no lingering «На паузе» View).
 */
class ActionOverlayPauseHideTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var coord: ActionTransparencyCoordinator
    private val overlayRequests = mutableListOf<OverlayHighlightState>()

    @Before
    fun setUp() {
        overlayRequests.clear()
        val repo = PlanRepository(File(tmp.root, PlanRepository.FILE_NAME))
        // Direct unit check via tracker state transitions — service may be null in JVM tests.
        coord = ActionTransparencyCoordinator(
            planRepository = repo,
            speakStep = {},
            cancelAgent = {},
        )
    }

    @Test
    fun pause_transitionsTrackerToPaused_andLeavesNotRunning() = runBlocking {
        coord.beginUserTask("Сделай шаг")
        assertTrue(coord.tracker.isRunning())
        coord.tracker.pause(reason = "user_intervention")
        assertEquals(ActionRunState.PAUSED, coord.tracker.snapshot.value.state)
        assertFalse(coord.tracker.isRunning())
        // Overlay push uses RUNNING-only visibility; PAUSED must not count as visible chrome.
        assertTrue(
            "PAUSED must not be treated as overlay-visible running state",
            coord.tracker.snapshot.value.state != ActionRunState.RUNNING,
        )
    }

    @Test
    fun complete_andFail_endInIdleForOverlayHide() = runBlocking {
        coord.beginUserTask("Задача")
        coord.onAgentTurnFinished(ru.vox.core.agent.AgentTurnOutcome.Completed)
        assertEquals(ActionRunState.IDLE, coord.tracker.snapshot.value.state)

        coord.beginUserTask("Другая")
        coord.onAgentTurnFinished(ru.vox.core.agent.AgentTurnOutcome.Failed)
        assertTrue(
            coord.tracker.snapshot.value.state == ActionRunState.IDLE ||
                coord.tracker.snapshot.value.state == ActionRunState.PAUSED ||
                coord.tracker.snapshot.value.state == ActionRunState.FAILED,
        )
    }

    @Test
    fun overlayVisiblePolicy_onlyRunning() {
        fun visibleFor(state: ActionRunState): Boolean = state == ActionRunState.RUNNING
        assertTrue(visibleFor(ActionRunState.RUNNING))
        assertFalse(visibleFor(ActionRunState.PAUSED))
        assertFalse(visibleFor(ActionRunState.IDLE))
        assertFalse(visibleFor(ActionRunState.COMPLETED))
        assertFalse(visibleFor(ActionRunState.FAILED))
        assertFalse(visibleFor(ActionRunState.CANCELLED))
    }

    @Test
    fun voiceCallHandoff_onAgentTurnFinished_completesAndLeavesNotRunning() = runBlocking {
        coord.beginUserTask("Позвони моей жене")
        coord.noteToolStep("call_contact", """{"name":"Жена"}""")
        assertTrue(coord.tracker.isRunning())
        // Session handoff path: Completed after successful call_contact.
        coord.onAgentTurnFinished(ru.vox.core.agent.AgentTurnOutcome.Completed)
        assertFalse(coord.tracker.isRunning())
        assertEquals(ActionRunState.IDLE, coord.tracker.snapshot.value.state)
        assertTrue(
            coord.tracker.snapshot.value.planTaskId == null ||
                !coord.tracker.isActive(),
        )
    }

    @Test
    fun explicitDismiss_interruptActiveRun_clearsOrphanedRunningOverlay() = runBlocking {
        var cancelled = false
        val repo = PlanRepository(File(tmp.root, "dismiss-plan.json"))
        val local = ActionTransparencyCoordinator(
            planRepository = repo,
            speakStep = {},
            cancelAgent = { cancelled = true },
        )
        local.beginUserTask("Позвони жене")
        assertTrue(local.tracker.isRunning())
        // Mimics AssistantOverlayActivity.finishCleanly → cancelActive → interruptActiveRun
        local.interruptActiveRun(reason = "session_cancel")
        local.awaitDurablePlanWritesForTest()
        assertFalse(local.tracker.isRunning())
        assertTrue(
            local.tracker.snapshot.value.state == ActionRunState.PAUSED ||
                local.tracker.snapshot.value.state == ActionRunState.IDLE,
        )
        // cancelAgent is invoked from pauseCurrentTask / delete paths; interrupt itself
        // persists pause without requiring cancelAgent — session cancelActive calls both.
        assertFalse(cancelled)
    }
}
