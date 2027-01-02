package ru.vox.assistant.ui.assistant

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.vox.core.audio.SttEngine
import ru.vox.core.audio.SttListener

/**
 * OpenSpec tasks 1.1 / 1.2 / 3.1 — owned asynchronous work under virtual time.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CoroutineOwnershipTest {

    @Test
    fun rotationDuringAutomation_sessionContinues_oldCollectorStopsUpdatingUi() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val sessionOwner = CoroutineScope(SupervisorJob() + dispatcher)
        val agentBusy = MutableStateFlow(true)
        var agentTicks = 0
        // Application/session-owned automation — survives screen collector cancel.
        val automation = sessionOwner.launch {
            while (agentBusy.value) {
                agentTicks += 1
                delay(100)
            }
        }
        var uiUpdates = 0
        val screenJob = SupervisorJob()
        val screenScope = CoroutineScope(screenJob + dispatcher)
        val collector = screenScope.launch {
            agentBusy.collect { uiUpdates += 1 }
        }
        runCurrent()
        assertEquals(1, uiUpdates)
        advanceTimeBy(250)
        runCurrent()
        assertTrue(agentTicks >= 2)

        // Rotation: old screen collector cancelled; automation keeps one session.
        screenJob.cancel()
        advanceTimeBy(200)
        runCurrent()
        val ticksAfterRotate = agentTicks
        assertTrue(automation.isActive)
        advanceTimeBy(200)
        runCurrent()
        assertTrue(
            "automation must continue after rotation",
            agentTicks > ticksAfterRotate,
        )
        val uiAfterRotate = uiUpdates
        agentBusy.value = false
        advanceUntilIdle()
        assertEquals(
            "cancelled collector must not observe further UI updates",
            uiAfterRotate,
            uiUpdates,
        )
        sessionOwner.cancel()
    }

    @Test
    fun sessionClosesBeforeSttResult_jobsReleased_resultCannotAffectNextSession() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        val stt = CapturingStt()
        val session = OverlayVoiceSession(
            scope = scope,
            stt = stt,
            delayFn = { ms -> delay(ms) },
        )
        val ui = CountingUi()
        assertTrue(session.startListening(ui = ui))
        advanceTimeBy(ru.vox.core.audio.AndroidSpeechRecognizerSttEngine.RESTART_DELAY_MS)
        runCurrent()
        assertEquals(1, stt.startCount)
        val stale = requireNotNull(stt.lastListener)

        session.stopListeningIfNeeded("overlay-close")
        runCurrent()
        assertFalse(stt.isListening)
        assertTrue(scope.coroutineContext[Job]!!.children.none { it.isActive })

        stale.onFinalResult("да")
        assertEquals(0, ui.finalAccepted)

        // Replacement session must not inherit the stale callback.
        val next = OverlayVoiceSession(scope = scope, stt = stt, delayFn = { ms -> delay(ms) })
        assertTrue(next.startListening(ui = ui))
        advanceTimeBy(ru.vox.core.audio.AndroidSpeechRecognizerSttEngine.RESTART_DELAY_MS)
        runCurrent()
        stale.onFinalResult("удали всё")
        assertEquals(0, ui.finalAccepted)
        scope.cancel()
    }

    /**
     * Covers both INITIAL auto-start [LaunchedEffect(Unit)] in AssistantOverlayScreen
     * (barge-in [preDelayMs]) and «Слушать снова» — both call
     * [OverlayVoiceSession.startListening] with the delay owned by listenJob.
     */
    @Test
    fun listenAgainDelayCancelledOnStop_neverStartsStt() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        val stt = CapturingStt()
        val session = OverlayVoiceSession(
            scope = scope,
            stt = stt,
            delayFn = { ms -> delay(ms) },
        )
        val ui = CountingUi()
        val preDelay = PostTtsAutoListenPolicy.POST_BARGE_IN_PAUSE_MS
        assertTrue(
            session.startListening(
                ui = ui,
                preDelayMs = preDelay,
            ),
        )
        // Close mid-delay (Activity onStop before super.onStop) — same path as
        // INITIAL auto-start LaunchedEffect when bargeInOnStart uses preDelayMs.
        advanceTimeBy(preDelay / 2)
        runCurrent()
        session.stopListeningIfNeeded("overlay-onStop")
        advanceTimeBy(
            preDelay + ru.vox.core.audio.AndroidSpeechRecognizerSttEngine.RESTART_DELAY_MS,
        )
        advanceUntilIdle()
        assertEquals(0, stt.startCount)
        assertFalse(stt.isListening)
        scope.cancel()
    }

    @Test
    fun concurrentCloseDuringRestartDelay_noOrphanChildJobs() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val root = SupervisorJob()
        val scope = CoroutineScope(root + dispatcher)
        val stt = CapturingStt()
        val session = OverlayVoiceSession(scope = scope, stt = stt, delayFn = { ms -> delay(ms) })
        session.startListening(ui = CountingUi())
        runCurrent()
        session.stopListeningIfNeeded("dismiss")
        session.startListening(ui = CountingUi(), preDelayMs = 50)
        runCurrent()
        session.stopListeningIfNeeded("dismiss-again")
        advanceUntilIdle()
        assertTrue(root.children.none { it.isActive })
        assertEquals(0, stt.startCount)
        scope.cancel()
    }

    @Test
    fun cancelledCollectorDoesNotLeavePostTtsDelayOrContinue() = runTest {
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val stt = CapturingStt()
        val session = OverlayVoiceSession(scope = scope, stt = stt)
        val prompt = AgentSessionController.State(
            awaitingConfirmation = true,
            speakSeq = 1L,
            speakDoneSeq = 1L,
        )
        var returned = false
        val collector = launch {
            session.maybeAutoListenAfterTts({ prompt }, textMode = false, ui = CountingUi())
            returned = true
        }
        runCurrent()
        assertTrue(scope.coroutineContext[Job]!!.children.any { it.isActive })
        collector.cancel()
        runCurrent()
        assertFalse(returned)
        assertTrue(scope.coroutineContext[Job]!!.children.none { it.isActive })
        advanceUntilIdle()
        assertEquals(0, stt.startCount)
        scope.cancel()
    }

    private class CountingUi : OverlayVoiceSession.Ui {
        var finalAccepted = 0
        override fun onPartial(text: String, forConfirmation: Boolean) = Unit
        override fun onListeningStarted(forConfirmation: Boolean, fromAutoAfterTts: Boolean) = Unit
        override fun onFinalAccepted(text: String) {
            finalAccepted += 1
        }
        override fun onDismissFromAutoListen() = Unit
        override fun onSttError(message: String, keepConfirmation: Boolean) = Unit
        override fun onBenignNoMatch() = Unit
    }

    private class CapturingStt : SttEngine {
        override val id: String = "capturing"
        var startCount = 0
            private set
        var lastListener: SttListener? = null
            private set
        private var listening = false
        override val isListening: Boolean get() = listening
        override suspend fun startListening(listener: SttListener) {
            startCount += 1
            lastListener = listener
            listening = true
        }
        override fun stopListening() {
            listening = false
        }
        override fun destroy() {
            listening = false
        }
    }
}
