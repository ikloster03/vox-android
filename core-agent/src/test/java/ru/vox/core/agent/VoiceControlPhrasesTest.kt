package ru.vox.core.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceControlPhrasesTest {

    @Test
    fun matchesPauseLastResume() {
        assertEquals(VoiceControlPhrases.Intent.PAUSE, VoiceControlPhrases.match("пауза"))
        assertEquals(VoiceControlPhrases.Intent.PAUSE, VoiceControlPhrases.match("Поставь на паузу!"))
        assertEquals(VoiceControlPhrases.Intent.LAST_ACTION, VoiceControlPhrases.match("что делалось последнее?"))
        assertEquals(VoiceControlPhrases.Intent.LAST_ACTION, VoiceControlPhrases.match("на чём остановились"))
        assertEquals(VoiceControlPhrases.Intent.RESUME, VoiceControlPhrases.match("продолжи"))
        assertEquals(VoiceControlPhrases.Intent.RESUME, VoiceControlPhrases.match("продолжай задачу"))
        assertNull(VoiceControlPhrases.match("открой телеграм"))
    }
}
