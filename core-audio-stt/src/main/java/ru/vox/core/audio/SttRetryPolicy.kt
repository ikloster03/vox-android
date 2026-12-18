package ru.vox.core.audio

import android.speech.SpeechRecognizer

/**
 * Policy for recovering from transient SpeechRecognizer start failures
 * (BUSY / SERVER_DISCONNECTED / CLIENT) via hard reset + retry.
 */
object SttRetryPolicy {

    /** Max automatic retries after the initial failed startListening. */
    const val MAX_RETRIES = 2

    /** Delay before 1st retry (ms). */
    const val RETRY_DELAY_MS_1 = 300L

    /** Delay before 2nd retry (ms). */
    const val RETRY_DELAY_MS_2 = 600L

    /**
     * Errors that often leave the recognizer stuck or half-destroyed on HyperOS /
     * Google AI Speech Recognition Service — require cancel+destroy+recreate.
     */
    fun isRecoverableStartError(errorCode: Int): Boolean =
        errorCode == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ||
            errorCode == SpeechRecognizer.ERROR_SERVER_DISCONNECTED ||
            errorCode == SpeechRecognizer.ERROR_CLIENT

    /**
     * @param attempt zero-based retry attempt that is about to run
     *        (0 = first retry after initial failure).
     */
    fun delayMsForRetryAttempt(attempt: Int): Long = when (attempt) {
        0 -> RETRY_DELAY_MS_1
        else -> RETRY_DELAY_MS_2
    }

    /**
     * @param retryCount how many retries have already been performed (0 = initial try failed).
     */
    fun shouldRetry(errorCode: Int, retryCount: Int): Boolean =
        isRecoverableStartError(errorCode) && retryCount < MAX_RETRIES
}
