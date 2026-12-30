package ru.vox.feature.a11y

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TelegramAdapterMessagesTest {

    @Test
    fun neverExposesForbiddenFakeSuccessCopyAsVerifiedMessage() {
        assertFalse(
            TelegramAdapter.MSG_SEND_VERIFIED.contains(
                TelegramAdapter.FORBIDDEN_FAKE_SUCCESS,
                ignoreCase = false,
            ),
        )
        assertFalse(
            TelegramAdapter.MSG_OPENED_CONTINUE.contains(
                TelegramAdapter.FORBIDDEN_FAKE_SUCCESS,
            ),
        )
        assertFalse(
            TelegramAdapter.MSG_SEND_NOT_CONFIRMED.contains(
                TelegramAdapter.FORBIDDEN_FAKE_SUCCESS,
            ),
        )
    }

    @Test
    fun incompletePathsTellModelNotToClaimSent() {
        assertTrue(
            TelegramAdapter.MSG_SEND_NOT_CONFIRMED.contains(
                "Не сообщай пользователю, что сообщение отправлено",
            ),
        )
        assertTrue(TelegramAdapter.MSG_OPENED_CONTINUE.contains("продолжаю через экран"))
        assertTrue(TelegramAdapter.TELEGRAM_PACKAGES.contains(TelegramAdapter.TELEGRAM_WEB_PACKAGE))
        assertTrue(TelegramAdapter.TELEGRAM_PACKAGES.contains(TelegramAdapter.TELEGRAM_PACKAGE))
    }

    @Test
    fun doNotResendBlindlyMarkerGuardsRecoveryDuplicate() {
        assertTrue(
            TelegramSendClickPolicy.MSG_DO_NOT_RESEND_BLINDLY.contains(
                "send_telegram_message",
            ),
        )
        assertTrue(
            TelegramSendClickPolicy.MSG_DO_NOT_RESEND_BLINDLY.contains("read_screen"),
        )
    }

    @Test
    fun sendButtonPollWindowCoversTelegramMicToSendAnimation() {
        // Adapter delegates discovery to TelegramSendButtonFinder with a ~1.5–2s poll.
        assertTrue(TelegramSendButtonFinder.POLL_TIMEOUT_MS in 1500L..2000L)
        assertTrue(TelegramSendButtonFinder.POLL_INTERVAL_MS <= 200L)
        assertTrue(
            TelegramSendButtonFinder.looksLikeSendLabel("Отправить"),
        )
        assertTrue(
            TelegramSendButtonFinder.looksLikeSendLabel("Send"),
        )
        assertFalse(
            TelegramSendButtonFinder.looksLikeSendLabel("Прикрепить медиа"),
        )
    }

    @Test
    fun recoveryConstantsMatchSpecBudget() {
        assertTrue(AppNavigationRecovery.MAX_BACK_STEPS in 2..3)
        assertEquals(1, AppNavigationRecovery.MAX_CLEAN_RELAUNCH)
        assertTrue(AppNavigationRecovery.BACK_SETTLE_MS in 350L..450L)
        assertTrue(TelegramAdapter.MSG_RELAUNCHED.contains("перезапущен"))
    }
}
