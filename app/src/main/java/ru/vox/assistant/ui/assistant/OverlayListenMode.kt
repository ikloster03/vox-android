package ru.vox.assistant.ui.assistant

/**
 * Overlay auto-listen after TTS. Confirmation uses yes/no listen mode;
 * clarification must submit ordinary text.
 */
object OverlayListenMode {
    fun forConfirmationListen(
        awaitingConfirmation: Boolean,
        awaitingClarification: Boolean,
    ): Boolean = awaitingConfirmation && !awaitingClarification
}
