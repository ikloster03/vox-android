package ru.vox.assistant.ui.assistant

import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ru.vox.assistant.data.PlanMutationResult
import ru.vox.assistant.data.PlanRepository
import ru.vox.assistant.data.PlanTaskStatus
import ru.vox.assistant.ui.plan.PlanListFormatting
import ru.vox.core.agent.ActionRunState
import ru.vox.core.data.storage.StorageDispatchers
import ru.vox.feature.a11y.ActionStopOverlayPolicy

/**
 * Visibility + cancel semantics for the overlay Stop button.
 */
class ActionOverlayStopButtonTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var dispatchers: StorageDispatchers
    private lateinit var repo: PlanRepository
    private lateinit var coord: ActionTransparencyCoordinator
    private var agentCancelled = false
    private val mainBridgeHits = CopyOnWriteArrayList<String>()
    private val simulateMainThread = AtomicBoolean(false)

    @Before
    fun setUp() {
        agentCancelled = false
        mainBridgeHits.clear()
        simulateMainThread.set(false)
        val ioExecutor = Executors.newSingleThreadExecutor()
        dispatchers = StorageDispatchers(
            io = ioExecutor.asCoroutineDispatcher(),
            isMainThread = { simulateMainThread.get() },
            warnOnMainThread = true,
            onMainThreadBridge = { api, _ -> mainBridgeHits.add(api) },
        )
        repo = PlanRepository(
            File(tmp.root, PlanRepository.FILE_NAME),
            storageDispatchers = dispatchers,
        )
        coord = ActionTransparencyCoordinator(
            planRepository = repo,
            speakStep = {},
            cancelAgent = { agentCancelled = true },
            appScope = CoroutineScope(SupervisorJob() + dispatchers.io),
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

        simulateMainThread.set(true)
        val cancelled = coord.cancelFromOverlayStop()
        simulateMainThread.set(false)
        assertTrue(cancelled)
        assertTrue(coord.isUserOverlayStopInFlight())
        assertFalse(coord.tracker.isRunning())
        assertFalse(coord.tracker.isPaused())
        assertEquals(ActionRunState.IDLE, coord.tracker.snapshot.value.state)

        // Optimistic memory status is immediate.
        assertEquals(PlanTaskStatus.CANCELLED, repo.find(planId!!)?.status)

        coord.awaitDurablePlanWritesForTest()
        val stored = repo.find(planId)
        assertEquals(PlanTaskStatus.CANCELLED, stored?.status)
        assertFalse(PlanListFormatting.isOpen(stored!!.status))

        // Late CancellationException path must not flip CANCELLED → PAUSED.
        simulateMainThread.set(true)
        coord.interruptActiveRun(reason = "cancellation")
        simulateMainThread.set(false)
        coord.awaitDurablePlanWritesForTest()
        assertEquals(PlanTaskStatus.CANCELLED, repo.find(planId)?.status)
        assertFalse(agentCancelled) // session owns job cancel, not cancelAgent callback
        coord.clearUserOverlayStopFlag()
        assertFalse(coord.isUserOverlayStopInFlight())
        assertTrue(
            "Stop must not hit sync Plan bridges on the main-thread path: $mainBridgeHits",
            mainBridgeHits.isEmpty(),
        )
    }

    @Test
    fun stopDuringActiveRun_cancelsImmediately_planWriteOffMain_notOverwritten() = runBlocking {
        coord.beginUserTask("Отправь сообщение маме")
        val planId = requireNotNull(coord.tracker.snapshot.value.planTaskId)
        assertEquals(PlanTaskStatus.IN_PROGRESS, repo.find(planId)?.status)

        simulateMainThread.set(true)
        val cancelled = coord.cancelFromOverlayStop()
        simulateMainThread.set(false)
        assertTrue(cancelled)
        // Immediate: tracker idle + optimistic CANCELLED; durable write still in flight OK.
        assertEquals(ActionRunState.IDLE, coord.tracker.snapshot.value.state)
        assertEquals(PlanTaskStatus.CANCELLED, repo.find(planId)?.status)
        assertTrue(
            "debug main-thread storage guard must not fire on Stop: $mainBridgeHits",
            mainBridgeHits.isEmpty(),
        )

        coord.awaitDurablePlanWritesForTest()
        assertEquals(PlanTaskStatus.CANCELLED, repo.find(planId)?.status)

        // Late in-flight agent COMPLETED must not overwrite CANCELLED.
        val refused = repo.markCompletedAsync(planId)
        assertTrue(refused is PlanMutationResult.Ok)
        assertEquals(PlanTaskStatus.CANCELLED, repo.find(planId)?.status)
        assertTrue(mainBridgeHits.isEmpty())
    }

    @Test
    fun autoPause_stillUsesPaused_notCancelled() = runBlocking {
        coord.beginUserTask("Открой часы")
        val id = coord.tracker.snapshot.value.planTaskId!!
        simulateMainThread.set(true)
        coord.pauseFromUserIntervention()
        simulateMainThread.set(false)
        assertTrue(agentCancelled)
        // Optimistic PAUSED immediately.
        assertEquals(PlanTaskStatus.PAUSED, repo.find(id)?.status)
        coord.awaitDurablePlanWritesForTest()
        assertEquals(PlanTaskStatus.PAUSED, repo.find(id)?.status)
        assertTrue(mainBridgeHits.isEmpty())
    }
}
