package ru.vox.assistant.ui.assistant

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.vox.core.audio.SttEngine
import ru.vox.core.audio.SttListener

/**
 * Single-source-of-truth guarantees for mic-lifecycle flags owned by
 * [OverlayVoiceSession] (not duplicated Compose vars).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class OverlayVoiceSessionTest {

    private lateinit var stt: CapturingStt
    private lateinit var session: OverlayVoiceSession
    private lateinit var ui: RecordingUi

    @Before
    fun setUp() {
        stt = CapturingStt()
        session = OverlayVoiceSession(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            stt = stt,
            delayFn = { /* immediate clock */ },
        )
        ui = RecordingUi()
    }

    @Test
    fun agentConfirmationWhileListening_sttErrorKeepsConfirmation() = runBlocking {
        session.startListening(forConfirmation = false, fromAutoAfterTts = false, ui = ui)
        assertEquals(1, stt.startCount)
        assertFalse(session.awaitingVoiceConfirmation)

        // Agent enters yes/no while a non-confirm listen is still open.
        session.setAwaitingConfirmation(true)
        assertTrue(session.awaitingVoiceConfirmation)

        stt.lastListener!!.onError("STT ERROR_NO_MATCH (7): речь не распознана")

        assertTrue(
            "STT error during agent confirmation must keep confirmation flag",
            session.awaitingVoiceConfirmation,
        )
        assertEquals(1, ui.keepConfirmationErrors)
        assertEquals(0, ui.fatalErrors)
        assertEquals(
            "no mic restart after confirmation-keeping error",
            1,
            stt.startCount,
        )
    }

    @Test
    fun typingAfterConfirmationListen_lateCallbackDropped_noAutoListenRestart() = runBlocking {
        session.startListening(forConfirmation = true, fromAutoAfterTts = true, ui = ui)
        assertEquals(1, stt.startCount)
        assertTrue(session.awaitingVoiceConfirmation)
        assertTrue(session.autoListenAfterTts)
        val stale = stt.lastListener!!

        session.onTypingStarted()
        assertFalse(session.awaitingVoiceConfirmation)
        assertFalse(session.autoListenAfterTts)
        assertFalse(stt.isListening)

        stale.onFinalResult("да")
        stale.onError("STT ERROR_NO_MATCH (7): речь не распознана")

        assertEquals(0, ui.finalAccepted)
        assertEquals(0, ui.dismissFromAuto)
        assertEquals(0, ui.benignNoMatch)
        assertEquals(0, ui.keepConfirmationErrors)
        assertEquals(0, ui.fatalErrors)
        assertEquals(
            "late STT must not restart mic after typing",
            1,
            stt.startCount,
        )
        assertFalse(session.autoListenAfterTts)
        assertFalse(session.awaitingVoiceConfirmation)
    }

    @Test
    fun clarificationAndCompletion_clearConfirmation() {
        session.setAwaitingConfirmation(true)
        assertTrue(session.awaitingVoiceConfirmation)

        session.onConfirmationResolved()
        assertFalse(session.awaitingVoiceConfirmation)

        session.setAwaitingConfirmation(true)
        session.onConfirmationResolved()
        assertFalse(session.awaitingVoiceConfirmation)
    }

    private class RecordingUi : OverlayVoiceSession.Ui {
        var finalAccepted = 0
        var dismissFromAuto = 0
        var keepConfirmationErrors = 0
        var fatalErrors = 0
        var benignNoMatch = 0

        override fun onPartial(text: String, forConfirmation: Boolean) = Unit

        override fun onListeningStarted(forConfirmation: Boolean, fromAutoAfterTts: Boolean) = Unit

        override fun onFinalAccepted(text: String) {
            finalAccepted += 1
        }

        override fun onDismissFromAutoListen() {
            dismissFromAuto += 1
        }

        override fun onSttError(message: String, keepConfirmation: Boolean) {
            if (keepConfirmation) keepConfirmationErrors += 1 else fatalErrors += 1
        }

        override fun onBenignNoMatch() {
            benignNoMatch += 1
        }
    }

    private class CapturingStt : SttEngine {
        override val id: String = "capturing-stt"
        var startCount: Int = 0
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
