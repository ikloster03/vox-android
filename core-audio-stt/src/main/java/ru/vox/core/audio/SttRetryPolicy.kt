package ru.vox.core.audio

import android.speech.SpeechRecognizer

/**
 * Policy for recovering from transient SpeechRecognizer start failures
 * (BUSY / SERVER_DISCONNECTED / CLIENT) via hard reset + retry, and for rotating
 * to the next [android.speech.RecognitionService] after weak-match / language errors.
 */
object SttRetryPolicy {

    /** Max automatic retries after the initial failed startListening (same service). */
    const val MAX_RETRIES = 2

    /** Delay before 1st retry (ms). */
    const val RETRY_DELAY_MS_1 = 300L

    /** Delay before 2nd retry (ms). */
    const val RETRY_DELAY_MS_2 = 600L

    /** Delay before switching to the next RecognitionService (ms). */
    const val SERVICE_ROTATION_DELAY_MS = 200L

    /**
     * Errors that often leave the recognizer stuck or half-destroyed on HyperOS /
     * Google AI Speech Recognition Service — require cancel+destroy+recreate.
     */
    fun isRecoverableStartError(errorCode: Int): Boolean =
        errorCode == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ||
            errorCode == SpeechRecognizer.ERROR_SERVER_DISCONNECTED ||
            errorCode == SpeechRecognizer.ERROR_CLIENT

    /**
     * Errors that frequently indicate a bad / incomplete RecognitionService for the
     * requested language (notably AiAi on HyperOS for ru-RU) rather than user silence,
     * or a service that cannot use the mic (`ERROR_INSUFFICIENT_PERMISSIONS`).
     * Prefer rotating to the next ranked external service — do not burn same-service retries.
     */
    fun isServiceRotationError(errorCode: Int): Boolean =
        errorCode == SpeechRecognizer.ERROR_NO_MATCH ||
            errorCode == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
            errorCode == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ||
            errorCode == SpeechRecognizer.ERROR_SERVER ||
            errorCode == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS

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

    /**
     * @param remainingAlternatives how many other RecognitionService candidates are left
     *        after excluding the one that just failed.
     */
    fun shouldRotateService(errorCode: Int, remainingAlternatives: Int): Boolean =
        isServiceRotationError(errorCode) && remainingAlternatives > 0
}
