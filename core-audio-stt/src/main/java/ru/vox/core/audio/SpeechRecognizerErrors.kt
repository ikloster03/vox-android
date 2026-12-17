package ru.vox.core.audio

import android.speech.SpeechRecognizer

/**
 * Maps Android [SpeechRecognizer] error codes to clear Russian messages.
 */
object SpeechRecognizerErrors {

    fun toRussianMessage(errorCode: Int): String {
        val label = when (errorCode) {
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "ERROR_NETWORK_TIMEOUT (1)"
            SpeechRecognizer.ERROR_NETWORK -> "ERROR_NETWORK (2)"
            SpeechRecognizer.ERROR_AUDIO -> "ERROR_AUDIO (3)"
            SpeechRecognizer.ERROR_SERVER -> "ERROR_SERVER (4)"
            SpeechRecognizer.ERROR_CLIENT -> "ERROR_CLIENT (5)"
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "ERROR_SPEECH_TIMEOUT (6)"
            SpeechRecognizer.ERROR_NO_MATCH -> "ERROR_NO_MATCH (7)"
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "ERROR_RECOGNIZER_BUSY (8)"
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "ERROR_INSUFFICIENT_PERMISSIONS (9)"
            SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> "ERROR_TOO_MANY_REQUESTS (10)"
            SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> "ERROR_SERVER_DISCONNECTED (11)"
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> "ERROR_LANGUAGE_NOT_SUPPORTED (12)"
            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "ERROR_LANGUAGE_UNAVAILABLE (13)"
            SpeechRecognizer.ERROR_CANNOT_CHECK_SUPPORT -> "ERROR_CANNOT_CHECK_SUPPORT (14)"
            else -> "ERROR_UNKNOWN ($errorCode)"
        }
        val hint = when (errorCode) {
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
            SpeechRecognizer.ERROR_NETWORK,
            -> "нет сети или таймаут"
            SpeechRecognizer.ERROR_AUDIO -> "ошибка записи аудио"
            SpeechRecognizer.ERROR_SERVER,
            SpeechRecognizer.ERROR_SERVER_DISCONNECTED,
            -> "ошибка сервера распознавания"
            SpeechRecognizer.ERROR_CLIENT ->
                "клиентская ошибка (часто свой RecognitionService или вызов не с main thread)"
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "речь не обнаружена"
            SpeechRecognizer.ERROR_NO_MATCH -> "речь не распознана"
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "распознаватель занят"
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "нет разрешения RECORD_AUDIO"
            SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> "слишком много запросов"
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
            -> "язык не поддерживается"
            else -> "неизвестная ошибка STT"
        }
        return "STT $label: $hint"
    }
}
