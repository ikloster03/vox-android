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
    fun serviceRotationErrorsIncludeNoMatchAndLanguage() {
        assertTrue(SttRetryPolicy.isServiceRotationError(SpeechRecognizer.ERROR_NO_MATCH))
        assertTrue(SttRetryPolicy.isServiceRotationError(SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED))
        assertTrue(SttRetryPolicy.isServiceRotationError(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE))
        assertTrue(SttRetryPolicy.isServiceRotationError(SpeechRecognizer.ERROR_SERVER))
        assertTrue(SttRetryPolicy.isServiceRotationError(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS))
        assertFalse(SttRetryPolicy.isServiceRotationError(SpeechRecognizer.ERROR_SPEECH_TIMEOUT))
        assertFalse(SttRetryPolicy.isServiceRotationError(SpeechRecognizer.ERROR_RECOGNIZER_BUSY))
    }

    @Test
    fun insufficientPermissionsRotatesWithoutSameServiceRetry() {
        assertFalse(SttRetryPolicy.shouldRetry(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS, retryCount = 0))
        assertTrue(
            SttRetryPolicy.shouldRotateService(
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS,
                remainingAlternatives = 2,
            ),
        )
        assertFalse(
            SttRetryPolicy.shouldRotateService(
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS,
                remainingAlternatives = 0,
            ),
        )
    }

    @Test
    fun shouldRotateOnlyWhenAlternativesRemain() {
        assertTrue(SttRetryPolicy.shouldRotateService(SpeechRecognizer.ERROR_NO_MATCH, remainingAlternatives = 2))
        assertFalse(SttRetryPolicy.shouldRotateService(SpeechRecognizer.ERROR_NO_MATCH, remainingAlternatives = 0))
        assertFalse(SttRetryPolicy.shouldRotateService(SpeechRecognizer.ERROR_CLIENT, remainingAlternatives = 3))
    }

    @Test
    fun retriesUpToTwoTimesWithIncreasingDelay() {
        assertTrue(SttRetryPolicy.shouldRetry(SpeechRecognizer.ERROR_SERVER_DISCONNECTED, retryCount = 0))
        assertTrue(SttRetryPolicy.shouldRetry(SpeechRecognizer.ERROR_RECOGNIZER_BUSY, retryCount = 1))
        assertFalse(SttRetryPolicy.shouldRetry(SpeechRecognizer.ERROR_RECOGNIZER_BUSY, retryCount = 2))

        assertEquals(300L, SttRetryPolicy.delayMsForRetryAttempt(0))
        assertEquals(600L, SttRetryPolicy.delayMsForRetryAttempt(1))
        assertEquals(SttRetryPolicy.MAX_RETRIES, 2)
        assertEquals(200L, SttRetryPolicy.SERVICE_ROTATION_DELAY_MS)
    }

    @Test
    fun busyAfterDisconnectRequiresHardResetRetryPath() {
        // Mirrors Xiaomi log: error 11 → retry without destroy → error 8.
        // Policy must treat BOTH as recoverable so the engine hard-resets before each retry.
        assertTrue(SttRetryPolicy.shouldRetry(SpeechRecognizer.ERROR_SERVER_DISCONNECTED, 0))
        assertTrue(SttRetryPolicy.shouldRetry(SpeechRecognizer.ERROR_RECOGNIZER_BUSY, 1))
        assertFalse(SttRetryPolicy.shouldRetry(SpeechRecognizer.ERROR_RECOGNIZER_BUSY, 2))
    }

    @Test
    fun noMatchTriggersServiceRotationNotSameServiceRetry() {
        assertFalse(SttRetryPolicy.shouldRetry(SpeechRecognizer.ERROR_NO_MATCH, retryCount = 0))
        assertTrue(SttRetryPolicy.shouldRotateService(SpeechRecognizer.ERROR_NO_MATCH, remainingAlternatives = 1))
    }
}
