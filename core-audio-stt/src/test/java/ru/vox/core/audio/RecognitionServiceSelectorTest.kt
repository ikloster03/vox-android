package ru.vox.core.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecognitionServiceSelectorTest {

    private val own = "ru.vox.assistant"

    @Test
    fun excludesOwnPackage_andPrefersGoogle() {
        val selected = RecognitionServiceSelector.select(
            ownPackage = own,
            candidates = listOf(
                RecognitionServiceSelector.ServiceCandidate(own, "ru.vox.feature.voice.VoxRecognitionService"),
                RecognitionServiceSelector.ServiceCandidate(
                    "com.google.android.googlequicksearchbox",
                    "com.google.android.voicesearch.serviceapi.GoogleRecognitionService",
                ),
                RecognitionServiceSelector.ServiceCandidate(
                    "com.xiaomi.voiceassist",
                    "com.xiaomi.voiceassist.RecognitionService",
                ),
            ),
        )
        assertEquals("com.google.android.googlequicksearchbox", selected?.packageName)
    }

    @Test
    fun prefersGoogleAsOverOthers() {
        val selected = RecognitionServiceSelector.select(
            ownPackage = own,
            candidates = listOf(
                RecognitionServiceSelector.ServiceCandidate("com.other.stt", "a.B"),
                RecognitionServiceSelector.ServiceCandidate("com.google.android.as", "com.google.android.as.Speech"),
                RecognitionServiceSelector.ServiceCandidate("com.google.android.tts", "com.google.android.tts.Rec"),
            ),
        )
        assertEquals("com.google.android.as", selected?.packageName)
    }

    @Test
    fun fallsBackToXiaomiThenAnyExternal() {
        val xiaomi = RecognitionServiceSelector.select(
            ownPackage = own,
            candidates = listOf(
                RecognitionServiceSelector.ServiceCandidate(own, "ru.vox.feature.voice.VoxRecognitionService"),
                RecognitionServiceSelector.ServiceCandidate("com.miui.voiceassist", "x.Y"),
            ),
        )
        assertEquals("com.miui.voiceassist", xiaomi?.packageName)

        val other = RecognitionServiceSelector.select(
            ownPackage = own,
            candidates = listOf(
                RecognitionServiceSelector.ServiceCandidate(own, "ru.vox.feature.voice.VoxRecognitionService"),
                RecognitionServiceSelector.ServiceCandidate("com.samsung.android.bixby.agent", "s.T"),
            ),
        )
        assertEquals("com.samsung.android.bixby.agent", other?.packageName)
    }

    @Test
    fun returnsNullWhenOnlyOwnServicePresent() {
        val selected = RecognitionServiceSelector.select(
            ownPackage = own,
            candidates = listOf(
                RecognitionServiceSelector.ServiceCandidate(own, "ru.vox.feature.voice.VoxRecognitionService"),
            ),
        )
        assertNull(selected)
        assertTrue(
            RecognitionServiceSelector.isOwnPackage(
                own,
                RecognitionServiceSelector.ServiceCandidate(own, "X"),
            ),
        )
    }
}
