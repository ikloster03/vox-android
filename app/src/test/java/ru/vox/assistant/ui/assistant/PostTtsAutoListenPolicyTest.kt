package ru.vox.assistant.ui.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PostTtsAutoListenPolicyTest {

    @Test
    fun shouldAutoListen_onlyWhenIdleVoiceModeAndDoneMatchesSpeak() {
        assertTrue(
            PostTtsAutoListenPolicy.shouldAutoListen(
                textMode = false,
                busy = false,
                speakDoneSeq = 5L,
                expectedSpeakSeq = 5L,
            ),
        )
        assertFalse(
            PostTtsAutoListenPolicy.shouldAutoListen(
                textMode = true,
                busy = false,
                speakDoneSeq = 5L,
                expectedSpeakSeq = 5L,
            ),
        )
        assertFalse(
            PostTtsAutoListenPolicy.shouldAutoListen(
                textMode = false,
                busy = true,
                speakDoneSeq = 5L,
                expectedSpeakSeq = 5L,
            ),
        )
        assertFalse(
            PostTtsAutoListenPolicy.shouldAutoListen(
                textMode = false,
                busy = false,
                speakDoneSeq = 4L,
                expectedSpeakSeq = 5L,
            ),
        )
        assertFalse(
            PostTtsAutoListenPolicy.shouldAutoListen(
                textMode = false,
                busy = false,
                speakDoneSeq = 0L,
                expectedSpeakSeq = 0L,
            ),
        )
        assertFalse(
            PostTtsAutoListenPolicy.shouldAutoListen(
                textMode = false,
                busy = false,
                speakDoneSeq = 5L,
                expectedSpeakSeq = 5L,
                interruptedSpeakSeq = 5L,
            ),
        )
    }

    @Test
    fun benignNoSpeechErrors_doNotSpam() {
        assertTrue(PostTtsAutoListenPolicy.isBenignNoSpeechError("STT ERROR_NO_MATCH (7): речь не распознана"))
        assertTrue(PostTtsAutoListenPolicy.isBenignNoSpeechError("STT ERROR_SPEECH_TIMEOUT (6): речь не обнаружена"))
        assertFalse(PostTtsAutoListenPolicy.isBenignNoSpeechError("STT ERROR_CLIENT (5): клиентская ошибка"))
    }

    @Test
    fun dismissPhrases_closeOverlay() {
        assertTrue(PostTtsAutoListenPolicy.isDismissPhrase("нет"))
        assertTrue(PostTtsAutoListenPolicy.isDismissPhrase("Хватит"))
        assertTrue(PostTtsAutoListenPolicy.isDismissPhrase("закрой"))
        assertTrue(PostTtsAutoListenPolicy.isDismissPhrase("отмена"))
        assertFalse(PostTtsAutoListenPolicy.isDismissPhrase("да, отправь ещё раз"))
        assertFalse(PostTtsAutoListenPolicy.isDismissPhrase("погода в москве"))
    }

    @Test
    fun fallbackTimeout_scalesWithTextButCaps() {
        assertEquals(
            PostTtsAutoListenPolicy.TTS_DONE_FALLBACK_MIN_MS,
            PostTtsAutoListenPolicy.fallbackTimeoutMs(0),
        )
        assertEquals(
            PostTtsAutoListenPolicy.TTS_DONE_FALLBACK_MIN_MS,
            PostTtsAutoListenPolicy.fallbackTimeoutMs(50),
        )
        val mid = PostTtsAutoListenPolicy.fallbackTimeoutMs(200)
        assertTrue(mid > PostTtsAutoListenPolicy.TTS_DONE_FALLBACK_MIN_MS)
        assertTrue(mid < PostTtsAutoListenPolicy.TTS_DONE_FALLBACK_MAX_MS)
        assertEquals(200 * PostTtsAutoListenPolicy.TTS_DONE_FALLBACK_PER_CHAR_MS, mid)
        assertEquals(
            PostTtsAutoListenPolicy.TTS_DONE_FALLBACK_MAX_MS,
            PostTtsAutoListenPolicy.fallbackTimeoutMs(10_000),
        )
    }

    @Test
    fun postTtsPause_isShortToAvoidEcho() {
        assertTrue(PostTtsAutoListenPolicy.POST_TTS_PAUSE_MS in 250L..350L)
        assertTrue(PostTtsAutoListenPolicy.POST_BARGE_IN_PAUSE_MS in 100L..200L)
    }
}
