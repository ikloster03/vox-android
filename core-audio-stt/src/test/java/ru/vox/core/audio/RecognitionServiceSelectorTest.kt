package ru.vox.core.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecognitionServiceSelectorTest {

    private val own = "ru.vox.assistant"

    private fun c(pkg: String, cls: String = "$pkg.Rec") =
        RecognitionServiceSelector.ServiceCandidate(pkg, cls)

    @Test
    fun excludesOwnPackage_andPrefersGoogleTtsOverSearch() {
        val selected = RecognitionServiceSelector.select(
            ownPackage = own,
            candidates = listOf(
                c(own, "ru.vox.feature.voice.VoxRecognitionService"),
                c(
                    "com.google.android.googlequicksearchbox",
                    "com.google.android.voicesearch.serviceapi.GoogleRecognitionService",
                ),
                c("com.xiaomi.voiceassist", "com.xiaomi.voiceassist.RecognitionService"),
            ),
        )
        assertEquals("com.google.android.googlequicksearchbox", selected?.packageName)
    }

    @Test
    fun prefersGoogleTtsOverAiAi() {
        val selected = RecognitionServiceSelector.select(
            ownPackage = own,
            candidates = listOf(
                c("com.other.stt", "a.B"),
                c("com.google.android.as", "com.google.android.as.Speech"),
                c("com.google.android.tts", "com.google.android.tts.Rec"),
            ),
        )
        assertEquals("com.google.android.tts", selected?.packageName)
    }

    @Test
    fun prefersSearchBoxOverAiAiWhenTtsMissing() {
        val selected = RecognitionServiceSelector.select(
            ownPackage = own,
            candidates = listOf(
                c("com.google.android.as", "com.google.android.as.Speech"),
                c(
                    "com.google.android.googlequicksearchbox",
                    "com.google.android.voicesearch.serviceapi.GoogleRecognitionService",
                ),
            ),
        )
        assertEquals("com.google.android.googlequicksearchbox", selected?.packageName)
    }

    @Test
    fun rankOrdersTtsThenSearchThenAiAi() {
        val ranked = RecognitionServiceSelector.rank(
            ownPackage = own,
            candidates = listOf(
                c(own, "Own"),
                c("com.google.android.as", "As"),
                c("com.other.stt", "Other"),
                c("com.google.android.tts", "Tts"),
                c("com.google.android.googlequicksearchbox", "Search"),
            ),
        )
        assertEquals(
            listOf(
                "com.google.android.tts",
                "com.google.android.googlequicksearchbox",
                "com.google.android.as",
                "com.other.stt",
            ),
            ranked.map { it.packageName },
        )
    }

    @Test
    fun preferredPinWinsAndStillRanksFallback() {
        val pin = "com.google.android.as/com.google.android.as.Speech"
        val ranked = RecognitionServiceSelector.rank(
            ownPackage = own,
            candidates = listOf(
                c("com.google.android.tts", "Tts"),
                c("com.google.android.as", "com.google.android.as.Speech"),
                c("com.google.android.googlequicksearchbox", "Search"),
            ),
            preferredComponentFlattened = pin,
        )
        assertEquals("com.google.android.as", ranked.first().packageName)
        assertEquals(
            listOf(
                "com.google.android.as",
                "com.google.android.tts",
                "com.google.android.googlequicksearchbox",
            ),
            ranked.map { it.packageName },
        )
    }

    @Test
    fun preferredPackageOnlyPinWorks() {
        val selected = RecognitionServiceSelector.select(
            ownPackage = own,
            candidates = listOf(
                c("com.google.android.tts", "Tts"),
                c("com.google.android.as", "As"),
            ),
            preferredComponentFlattened = "com.google.android.as",
        )
        assertEquals("com.google.android.as", selected?.packageName)
    }

    @Test
    fun fallsBackToXiaomiThenAnyExternal() {
        val xiaomi = RecognitionServiceSelector.select(
            ownPackage = own,
            candidates = listOf(
                c(own, "ru.vox.feature.voice.VoxRecognitionService"),
                c("com.miui.voiceassist", "x.Y"),
            ),
        )
        assertEquals("com.miui.voiceassist", xiaomi?.packageName)

        val other = RecognitionServiceSelector.select(
            ownPackage = own,
            candidates = listOf(
                c(own, "ru.vox.feature.voice.VoxRecognitionService"),
                c("com.samsung.android.bixby.agent", "s.T"),
            ),
        )
        assertEquals("com.samsung.android.bixby.agent", other?.packageName)
    }

    @Test
    fun returnsNullWhenOnlyOwnServicePresent() {
        val selected = RecognitionServiceSelector.select(
            ownPackage = own,
            candidates = listOf(
                c(own, "ru.vox.feature.voice.VoxRecognitionService"),
            ),
        )
        assertNull(selected)
        assertTrue(RecognitionServiceSelector.rank(own, listOf(c(own, "X"))).isEmpty())
        assertTrue(
            RecognitionServiceSelector.isOwnPackage(
                own,
                c(own, "X"),
            ),
        )
    }

    @Test
    fun friendlyLabelKnownPackages() {
        assertEquals(
            "Google Speech Services",
            RecognitionServiceSelector.friendlyLabelForPackage("com.google.android.tts"),
        )
        assertEquals(
            "Android System Intelligence (AiAi)",
            RecognitionServiceSelector.friendlyLabelForPackage("com.google.android.as"),
        )
    }

    @Test
    fun autoRankExcludesHomeAssistantCompanion() {
        val ha = c("io.homeassistant.companion.android.minimal", "HaRecognitionService")
        val google = c("com.google.android.tts", "GoogleRecognitionService")
        assertTrue(RecognitionServiceSelector.isLikelyNonSttPackage(ha.packageName))
        val ranked = RecognitionServiceSelector.rank(
            ownPackage = own,
            candidates = listOf(ha, google, c(own, "VoxRecognitionService")),
        )
        assertEquals(listOf(google), ranked)
    }

    @Test
    fun pinnedHomeAssistantStillSelectable() {
        val ha = c("io.homeassistant.companion.android.minimal", "HaRecognitionService")
        val google = c("com.google.android.tts", "GoogleRecognitionService")
        val ranked = RecognitionServiceSelector.rank(
            ownPackage = own,
            candidates = listOf(ha, google),
            preferredComponentFlattened = ha.componentFlattened,
        )
        assertEquals(ha, ranked.first())
        assertTrue(ranked.contains(google))
    }

    @Test
    fun autoRankExcludesGrokAndClaudeAssistants() {
        val grok = c("ai.x.grok.bot", "expo.modules.nativehelpers.GrokBotRecognitionService")
        val claude = c("com.anthropic.claude", "com.anthropic.claude.bell.assist.ClaudeRecognitionService")
        val google = c("com.google.android.tts", "GoogleRecognitionService")
        assertTrue(RecognitionServiceSelector.isLikelyNonSttPackage(grok.packageName))
        assertTrue(RecognitionServiceSelector.isLikelyNonSttPackage(claude.packageName))
        val ranked = RecognitionServiceSelector.rank(
            ownPackage = own,
            candidates = listOf(grok, claude, google, c(own, "VoxRecognitionService")),
        )
        assertEquals(listOf(google), ranked)
    }
}
