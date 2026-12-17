package ru.vox.core.audio

import android.speech.SpeechRecognizer
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechRecognizerErrorsTest {

    @Test
    fun mapsClientNetworkNoMatchAndPermissions() {
        val client = SpeechRecognizerErrors.toRussianMessage(SpeechRecognizer.ERROR_CLIENT)
        assertTrue(client.contains("ERROR_CLIENT (5)"))
        assertTrue(client.contains("клиентская"))

        val network = SpeechRecognizerErrors.toRussianMessage(SpeechRecognizer.ERROR_NETWORK)
        assertTrue(network.contains("ERROR_NETWORK (2)"))

        val noMatch = SpeechRecognizerErrors.toRussianMessage(SpeechRecognizer.ERROR_NO_MATCH)
        assertTrue(noMatch.contains("ERROR_NO_MATCH (7)"))

        val perms = SpeechRecognizerErrors.toRussianMessage(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS)
        assertTrue(perms.contains("ERROR_INSUFFICIENT_PERMISSIONS (9)"))
        assertTrue(perms.contains("RECORD_AUDIO"))
    }
}
