package ru.vox.assistant.ui.assistant

import ru.vox.feature.a11y.TelegramAdapter
import ru.vox.feature.a11y.TelegramSendClickPolicy

/**
 * Whether a failed [send_telegram_message] may arm UI recovery queries.
 * Unconfirmed sends and recipient-gate failures must never blind-resend.
 */
object TelegramSendRecoveryPolicy {
    fun shouldArmUiRecovery(failureMessage: String): Boolean =
        !TelegramAdapter.isRecipientGateFailure(failureMessage) &&
            !failureMessage.contains(TelegramSendClickPolicy.MSG_DO_NOT_RESEND_BLINDLY)
}
