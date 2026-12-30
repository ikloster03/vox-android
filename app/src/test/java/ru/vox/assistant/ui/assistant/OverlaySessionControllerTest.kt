package ru.vox.assistant.ui.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlaySessionControllerTest {

    @Test
    fun shouldRestartSession_whenInvocationIdChanges() {
        assertTrue(OverlaySessionController.shouldRestartSession(1L, 2L))
        assertTrue(OverlaySessionController.shouldRestartSession(0L, 99L))
    }

    @Test
    fun shouldRestartSession_falseWhenSameOrZeroNew() {
        assertFalse(OverlaySessionController.shouldRestartSession(5L, 5L))
        assertFalse(OverlaySessionController.shouldRestartSession(5L, 0L))
        assertFalse(OverlaySessionController.shouldRestartSession(0L, 0L))
    }

    @Test
    fun resetToListening_clearsResponseAndBusy() {
        val snap = OverlaySessionController.resetToListening("Слушаю…")
        assertEquals(AssistUiPhase.Listening, snap.phase)
        assertEquals("Слушаю…", snap.statusLine)
        assertEquals("", snap.responseText)
        assertEquals("", snap.partial)
        assertEquals("", snap.userPhrase)
        assertEquals(null, snap.confirmationSummary)
        assertFalse(snap.busy)
        assertFalse(snap.textMode)
        assertEquals("", snap.typedCommand)
    }

    @Test
    fun responseStatusHeader_isShortDoneLabelNotBody() {
        assertEquals(
            "Готово",
            OverlaySessionController.responseStatusHeader("Готово"),
        )
    }

    @Test
    fun confirmationStatusHeader_usesConfirmTitle() {
        assertEquals(
            "Подтверждение",
            OverlaySessionController.confirmationStatusHeader("Подтверждение"),
        )
    }

    @Test
    fun resolveInvocationId_prefersExtraThenFallback() {
        assertEquals(42L, OverlaySessionController.resolveInvocationId(42L, 7L))
        assertEquals(7L, OverlaySessionController.resolveInvocationId(0L, 7L))
    }

    @Test
    fun resolveConfirmationReply_voiceAndTypedShareMatcher() {
        // Voice path and typed path must agree for assent, veto, and ambiguity.
        val cases = listOf(
            "да, конечно" to OverlaySessionController.ConfirmationReply.CONFIRM,
            "подтверждаю" to OverlaySessionController.ConfirmationReply.CONFIRM,
            "нет, не делай" to OverlaySessionController.ConfirmationReply.CANCEL,
            "не подтверждаю" to OverlaySessionController.ConfirmationReply.CANCEL,
            "do not confirm" to OverlaySessionController.ConfirmationReply.CANCEL,
            "да нет" to OverlaySessionController.ConfirmationReply.REPROMPT,
            "отправь сообщение маме да" to OverlaySessionController.ConfirmationReply.REPROMPT,
        )
        for ((utterance, expected) in cases) {
            assertEquals(
                "voice/typed mismatch for '$utterance'",
                expected,
                OverlaySessionController.resolveConfirmationReply(utterance),
            )
        }
    }

    @Test
    fun lateSttCallback_afterInvalidate_neverResolvesConfirmation() {
        val gate = SttListenGate()
        val token = gate.begin(reason = "confirm-listen")
        gate.invalidate(reason = "phrase-accepted")
        // Late STT must be dropped before matcher / agent submit.
        assertFalse(gate.shouldAccept(token))
        // Matcher itself still classifies the text, but the gate blocks submission.
        assertEquals(
            OverlaySessionController.ConfirmationReply.CONFIRM,
            OverlaySessionController.resolveConfirmationReply("да, конечно"),
        )
    }
}
