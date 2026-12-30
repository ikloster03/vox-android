package ru.vox.assistant.ui.assistant

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.feature.a11y.TelegramAdapter
import ru.vox.feature.a11y.TelegramSendClickPolicy

/**
 * After an unconfirmed send the Plan row may be PAUSED. Resume must not arm a
 * blind UI resend — check the screen or ask, never send again automatically.
 */
class TelegramResumeNoBlindResendTest {

    @Test
    fun unconfirmedSend_doesNotArmUiRecovery() {
        val unconfirmed =
            "Отправка не подтверждена в ленте чата. " +
                TelegramSendClickPolicy.MSG_DO_NOT_RESEND_BLINDLY
        assertFalse(TelegramSendRecoveryPolicy.shouldArmUiRecovery(unconfirmed))
    }

    @Test
    fun preSendNavFailure_mayArmUiRecovery() {
        assertTrue(
            TelegramSendRecoveryPolicy.shouldArmUiRecovery(
                "Открыт Telegram — продолжаю через экран. Не найдено поле поиска.",
            ),
        )
    }

    @Test
    fun recipientGateFailure_doesNotArmUiRecovery() {
        assertFalse(
            TelegramSendRecoveryPolicy.shouldArmUiRecovery(
                TelegramAdapter.MSG_RECIPIENT_AMBIGUOUS,
            ),
        )
    }
}
