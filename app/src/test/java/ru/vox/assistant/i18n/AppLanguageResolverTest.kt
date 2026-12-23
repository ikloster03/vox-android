package ru.vox.assistant.i18n

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class AppLanguageResolverTest {

    @Test
    fun system_russianLocale_resolvesToRu() {
        assertEquals(
            EffectiveAppLanguage.RU,
            AppLanguageResolver.resolveEffective(AppLanguage.SYSTEM, Locale("ru", "RU")),
        )
        assertEquals(
            EffectiveAppLanguage.RU,
            AppLanguageResolver.resolveEffective(AppLanguage.SYSTEM, Locale.forLanguageTag("ru")),
        )
    }

    @Test
    fun system_englishLocale_resolvesToEn() {
        assertEquals(
            EffectiveAppLanguage.EN,
            AppLanguageResolver.resolveEffective(AppLanguage.SYSTEM, Locale.US),
        )
    }

    @Test
    fun system_nonRussianLocales_fallBackToEn() {
        listOf(
            Locale.GERMANY,
            Locale.JAPAN,
            Locale.FRANCE,
            Locale("es", "ES"),
            Locale("zh", "CN"),
        ).forEach { locale ->
            assertEquals(
                "Expected EN fallback for $locale",
                EffectiveAppLanguage.EN,
                AppLanguageResolver.resolveEffective(AppLanguage.SYSTEM, locale),
            )
        }
    }

    @Test
    fun explicitEn_overridesRussianSystem() {
        assertEquals(
            EffectiveAppLanguage.EN,
            AppLanguageResolver.resolveEffective(AppLanguage.EN, Locale("ru", "RU")),
        )
    }

    @Test
    fun explicitRu_overridesEnglishSystem() {
        assertEquals(
            EffectiveAppLanguage.RU,
            AppLanguageResolver.resolveEffective(AppLanguage.RU, Locale.US),
        )
    }

    @Test
    fun bcp47_tags() {
        assertEquals("en-US", EffectiveAppLanguage.EN.toBcp47())
        assertEquals("ru-RU", EffectiveAppLanguage.RU.toBcp47())
    }

    @Test
    fun fromStorage_defaultsToSystem() {
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromStorage(null))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromStorage("bogus"))
        assertEquals(AppLanguage.EN, AppLanguage.fromStorage("en"))
        assertEquals(AppLanguage.RU, AppLanguage.fromStorage("RU"))
    }
}
