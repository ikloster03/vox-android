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
import ru.vox.assistant.data.PlanTaskStatus
import ru.vox.assistant.ui.plan.PlanListFormatting
import ru.vox.core.agent.ActionRunState
import ru.vox.feature.a11y.ActionStopOverlayPolicy

/**
 * Visibility + cancel semantics for the overlay Stop button.
 */
class ActionOverlayStopButtonTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var repo: PlanRepository
    private lateinit var coord: ActionTransparencyCoordinator
    private var agentCancelled = false

    @Before
    fun setUp() {
        agentCancelled = false
        repo = PlanRepository(File(tmp.root, PlanRepository.FILE_NAME))
        coord = ActionTransparencyCoordinator(
            planRepository = repo,
            speakStep = {},
            cancelAgent = { agentCancelled = true },
        )
    }

    @Test
    fun stopVisibility_onlyWhileRunning() {
        fun showStop(state: ActionRunState): Boolean = ActionStopOverlayPolicy.shouldShowStop(
            highlightSessionVisible = state == ActionRunState.RUNNING,
            suppressed = false,
        )
        assertTrue(showStop(ActionRunState.RUNNING))
        assertFalse(showStop(ActionRunState.PAUSED))
        assertFalse(showStop(ActionRunState.COMPLETED))
        assertFalse(showStop(ActionRunState.FAILED))
        assertFalse(showStop(ActionRunState.CANCELLED))
        assertFalse(showStop(ActionRunState.IDLE))
    }

    @Test
    fun cancelFromOverlayStop_marksCancelled_notPaused_andNoRetry() = runBlocking {
        coord.beginUserTask("Отправь сообщение маме")
        assertTrue(coord.tracker.isRunning())
        val planId = coord.tracker.snapshot.value.planTaskId
        assertFalse(planId.isNullOrBlank())

        val cancelled = coord.cancelFromOverlayStop()
        assertTrue(cancelled)
        assertTrue(coord.isUserOverlayStopInFlight())
        assertFalse(coord.tracker.isRunning())
        assertFalse(coord.tracker.isPaused())
        assertEquals(ActionRunState.IDLE, coord.tracker.snapshot.value.state)

        val stored = repo.find(planId!!)
        assertEquals(PlanTaskStatus.CANCELLED, stored?.status)
        assertFalse(PlanListFormatting.isOpen(stored!!.status))

        // Late CancellationException path must not flip CANCELLED → PAUSED.
        coord.interruptActiveRun(reason = "cancellation")
        assertEquals(PlanTaskStatus.CANCELLED, repo.find(planId)?.status)
        assertFalse(agentCancelled) // session owns job cancel, not cancelAgent callback
        coord.clearUserOverlayStopFlag()
        assertFalse(coord.isUserOverlayStopInFlight())
    }

    @Test
    fun autoPause_stillUsesPaused_notCancelled() = runBlocking {
        coord.beginUserTask("Открой часы")
        val id = coord.tracker.snapshot.value.planTaskId!!
        coord.pauseFromUserIntervention()
        assertTrue(agentCancelled)
        assertEquals(PlanTaskStatus.PAUSED, repo.find(id)?.status)
    }
}
