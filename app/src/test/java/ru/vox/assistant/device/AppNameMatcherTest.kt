package ru.vox.assistant.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppNameMatcherTest {

    private val catalog = listOf(
        AppNameMatcher.LauncherApp("Telegram", "org.telegram.messenger"),
        AppNameMatcher.LauncherApp("WhatsApp", "com.whatsapp"),
        AppNameMatcher.LauncherApp("Settings", "com.android.settings"),
        AppNameMatcher.LauncherApp("Camera", "com.android.camera"),
        AppNameMatcher.LauncherApp("Yandex", "ru.yandex.searchplugin"),
        AppNameMatcher.LauncherApp("Chrome", "com.android.chrome"),
    )

    @Test
    fun telegramAliases_resolveToTelegramPackage() {
        listOf("телеграмм", "телеграм", "тг", "Telegram", "telegram").forEach { query ->
            val match = AppNameMatcher.resolve(query, catalog)
            assertNotNull("Expected match for '$query'", match)
            assertEquals("org.telegram.messenger", match!!.packageName)
        }
        assertTrue(AppNameMatcher.aliasPackages("телеграмм").contains("org.telegram.messenger"))
    }

    @Test
    fun whatsappAndSettingsAliases() {
        assertEquals("com.whatsapp", AppNameMatcher.resolve("ватсап", catalog)?.packageName)
        assertEquals("com.whatsapp", AppNameMatcher.resolve("вотсап", catalog)?.packageName)
        assertEquals("com.android.settings", AppNameMatcher.resolve("настройки", catalog)?.packageName)
        assertEquals("com.android.camera", AppNameMatcher.resolve("камера", catalog)?.packageName)
        assertEquals("ru.yandex.searchplugin", AppNameMatcher.resolve("яндекс", catalog)?.packageName)
    }

    @Test
    fun exactPackageAndContainsLabel() {
        assertEquals(
            "org.telegram.messenger",
            AppNameMatcher.resolve("org.telegram.messenger", catalog)?.packageName,
        )
        assertEquals(
            "com.android.chrome",
            AppNameMatcher.resolve("chrom", catalog)?.packageName,
        )
    }
}
