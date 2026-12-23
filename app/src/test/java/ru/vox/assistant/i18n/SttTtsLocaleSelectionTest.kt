package ru.vox.assistant.i18n

import org.junit.Assert.assertEquals
import org.junit.Test
import ru.vox.core.agent.AgentLocale
import java.util.Locale

/**
 * Pure mapping tests for STT/TTS language tags from effective app language.
 */
class SttTtsLocaleSelectionTest {

    @Test
    fun effectiveEn_mapsToEnUsAndAgentEn() {
        val effective = AppLanguageResolver.resolveEffective(AppLanguage.EN, Locale("ru", "RU"))
        assertEquals(EffectiveAppLanguage.EN, effective)
        assertEquals("en-US", effective.toBcp47())
        assertEquals(Locale.forLanguageTag("en-US"), effective.toLocale())
        assertEquals(AgentLocale.EN, AgentLocale.fromLanguageTag(effective.toBcp47()))
    }

    @Test
    fun effectiveRu_mapsToRuRuAndAgentRu() {
        val effective = AppLanguageResolver.resolveEffective(AppLanguage.RU, Locale.US)
        assertEquals(EffectiveAppLanguage.RU, effective)
        assertEquals("ru-RU", effective.toBcp47())
        assertEquals(Locale.forLanguageTag("ru-RU"), effective.toLocale())
        assertEquals(AgentLocale.RU, AgentLocale.fromLanguageTag(effective.toBcp47()))
    }

    @Test
    fun systemGerman_sttUsesEnglish() {
        val effective = AppLanguageResolver.resolveEffective(AppLanguage.SYSTEM, Locale.GERMANY)
        assertEquals("en-US", effective.toBcp47())
    }
}
