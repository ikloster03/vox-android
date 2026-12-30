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
}
