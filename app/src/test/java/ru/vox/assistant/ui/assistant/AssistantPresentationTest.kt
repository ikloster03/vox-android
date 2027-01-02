package ru.vox.assistant.ui.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantPresentationTest {
    @Test
    fun rotationKeepsPromptAndRejectsLateEffects() {
        val session = AssistantPresentation()
        val first = session.attach(10, 0, 0)
        val prompt = OverlaySessionController.Snapshot(
            phase = AssistUiPhase.Confirmation,
            confirmationSummary = "Удалить задачу?",
        )
        session.render(first, prompt)
        assertTrue(session.consumeSpeech(first, 1))
        session.detach(first)
        val second = session.attach(10, 1, 0)
        session.render(first, OverlaySessionController.Snapshot())
        assertEquals(prompt, session.state.value)
        assertFalse(session.consumeSpeech(second, 1))
        assertFalse(session.consumeSpeech(first, 2))
        assertTrue(session.consumeDismissal(second, 1))
        assertFalse(session.consumeDismissal(second, 1))
    }

    @Test
    fun textAndHiddenHostsIgnoreSpeechAndFreshInvocationClearsDraft() {
        val session = AssistantPresentation()
        val first = session.attach(1, 0, 0)
        session.render(first, session.state.value.copy(textMode = true, typedCommand = "черновик"))
        assertFalse(session.consumeSpeech(first, 1))
        session.detach(first)
        assertFalse(session.consumeSpeech(first, 2))
        val next = session.attach(2, 2, 1)
        assertEquals(OverlaySessionController.Snapshot(), session.state.value)
        assertFalse(session.consumeDismissal(next, 1))
        assertTrue(session.consumeSpeech(next, 3))
    }
}
