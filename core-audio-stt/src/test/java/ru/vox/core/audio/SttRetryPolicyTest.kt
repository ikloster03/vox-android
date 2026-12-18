package ru.vox.core.audio

import android.speech.SpeechRecognizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SttRetryPolicyTest {

    @Test
    fun recoverableErrorsIncludeBusyDisconnectedAndClient() {
        assertTrue(SttRetryPolicy.isRecoverableStartError(SpeechRecognizer.ERROR_RECOGNIZER_BUSY))
        assertTrue(SttRetryPolicy.isRecoverableStartError(SpeechRecognizer.ERROR_SERVER_DISCONNECTED))
        assertTrue(SttRetryPolicy.isRecoverableStartError(SpeechRecognizer.ERROR_CLIENT))
        assertFalse(SttRetryPolicy.isRecoverableStartError(SpeechRecognizer.ERROR_NO_MATCH))
        assertFalse(SttRetryPolicy.isRecoverableStartError(SpeechRecognizer.ERROR_SPEECH_TIMEOUT))
    }

    @Test
    fun retriesUpToTwoTimesWithIncreasingDelay() {
        assertTrue(SttRetryPolicy.shouldRetry(SpeechRecognizer.ERROR_SERVER_DISCONNECTED, retryCount = 0))
        assertTrue(SttRetryPolicy.shouldRetry(SpeechRecognizer.ERROR_RECOGNIZER_BUSY, retryCount = 1))
        assertFalse(SttRetryPolicy.shouldRetry(SpeechRecognizer.ERROR_RECOGNIZER_BUSY, retryCount = 2))

        assertEquals(300L, SttRetryPolicy.delayMsForRetryAttempt(0))
        assertEquals(600L, SttRetryPolicy.delayMsForRetryAttempt(1))
        assertEquals(SttRetryPolicy.MAX_RETRIES, 2)
    }

    @Test
    fun busyAfterDisconnectRequiresHardResetRetryPath() {
        // Mirrors Xiaomi log: error 11 → retry without destroy → error 8.
        // Policy must treat BOTH as recoverable so the engine hard-resets before each retry.
        assertTrue(SttRetryPolicy.shouldRetry(SpeechRecognizer.ERROR_SERVER_DISCONNECTED, 0))
        assertTrue(SttRetryPolicy.shouldRetry(SpeechRecognizer.ERROR_RECOGNIZER_BUSY, 1))
        assertFalse(SttRetryPolicy.shouldRetry(SpeechRecognizer.ERROR_RECOGNIZER_BUSY, 2))
    }
}
