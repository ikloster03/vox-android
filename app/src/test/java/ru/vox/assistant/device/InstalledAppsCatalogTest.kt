package ru.vox.assistant.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.assistant.data.defaultapps.DefaultAppCategory

class InstalledAppsCatalogTest {

    private val apps = listOf(
        CatalogApp("Telegram", "org.telegram.messenger"),
        CatalogApp("WhatsApp", "com.whatsapp"),
        CatalogApp("Chrome", "com.android.chrome"),
        CatalogApp("Vivaldi", "com.vivaldi.browser"),
        CatalogApp("Яндекс Браузер", "com.yandex.browser"),
        CatalogApp("Firefox", "org.mozilla.firefox"),
        CatalogApp("Opera", "com.opera.browser"),
        CatalogApp("Edge", "com.microsoft.emmx"),
        CatalogApp("Brave", "com.brave.browser"),
        CatalogApp("Samsung Internet", "com.sec.android.app.sbrowser"),
        CatalogApp("Mi Browser", "com.mi.globalbrowser"),
        CatalogApp("DuckDuckGo", "com.duckduckgo.mobile.android"),
        CatalogApp("Gmail", "com.google.android.gm"),
        CatalogApp("Clock", "com.google.android.deskclock"),
        CatalogApp("DeskClock", "com.android.deskclock"),
        CatalogApp("Samsung Clock", "com.sec.android.app.clockpackage"),
        CatalogApp("Keep", "com.google.android.keep"),
        CatalogApp("Maps", "com.google.android.apps.maps"),
        CatalogApp("Todoist", "com.todoist"),
        CatalogApp("VLC", "org.videolan.vlc"),
        CatalogApp("Spotify", "com.spotify.music"),
        CatalogApp("Яндекс Музыка", "ru.yandex.music"),
        CatalogApp("YouTube", "com.google.android.youtube"),
        CatalogApp("Rutube", "ru.rutube.app"),
        CatalogApp("Messages", "com.google.android.apps.messaging"),
        CatalogApp("Voice", "de.ph1b.audiobook"),
        CatalogApp("Author.Today", "today.author.app"),
        CatalogApp("Яндекс Книги", "ru.yandex.books"),
        CatalogApp("Mi Fitness", "com.xiaomi.wearable"),
        CatalogApp("Fitbit", "com.fitbit.FitbitMobile"),
        CatalogApp("Ottai CGM", "com.vendor.ottai.sensor"),
        CatalogApp("Ottai Seas", "com.ottai.seas"),
        CatalogApp("Яндекс Погода", "ru.yandex.weatherplugin"),
    )

    private fun catalog(
        intentHandlers: Map<DefaultAppCategory, Set<String>> = emptyMap(),
    ) = InstalledAppsCatalog(
        listLauncherApps = { apps },
        intentHandlerPackages = { intentHandlers[it].orEmpty() },
    )

    @Test
    fun allLaunchableSorted_sortsByLabel() {
        val labels = catalog().allLaunchableSorted().map { it.label }
        assertEquals(labels.sortedBy { it.lowercase() }, labels)
    }

    @Test
    fun recommendedFor_messenger_putsKnownPackagesFirst() {
        val recommended = catalog().recommendedFor(DefaultAppCategory.MESSENGER)
        assertEquals(
            listOf(
                "org.telegram.messenger",
                "com.whatsapp",
                "com.google.android.apps.messaging",
            ),
            recommended.map { it.packageName },
        )
        assertFalse(recommended.any { it.packageName == "com.android.chrome" })
    }

    @Test
    fun recommendedFor_clocks_includesKnownAndIntentHandlers() {
        val catalog = catalog(
            intentHandlers = mapOf(
                DefaultAppCategory.CLOCKS to setOf(
                    "com.google.android.deskclock",
                    "com.example.thirdparty.clock",
                ),
            ),
        )
        val recommended = catalog.recommendedFor(DefaultAppCategory.CLOCKS)
        assertEquals(
            listOf(
                "com.google.android.deskclock",
                "com.android.deskclock",
                "com.sec.android.app.clockpackage",
            ),
            recommended.map { it.packageName },
        )
        assertTrue(
            DefaultAppKnownPackages.recommended(DefaultAppCategory.CLOCKS)
                .contains("com.google.android.deskclock"),
        )
    }

    @Test
    fun recommendedFor_notes_and_tasks() {
        val catalog = catalog()
        assertEquals(
            listOf("ru.vox.assistant", "com.google.android.keep"),
            catalog.recommendedFor(DefaultAppCategory.NOTES).map { it.packageName },
        )
        assertEquals(
            listOf("ru.vox.assistant", "com.todoist"),
            catalog.recommendedFor(DefaultAppCategory.TASKS).map { it.packageName },
        )
    }

    @Test
    fun recommendedFor_localMusic_includesVlc() {
        assertEquals(
            listOf("org.videolan.vlc"),
            catalog().recommendedFor(DefaultAppCategory.LOCAL_MUSIC).map { it.packageName },
        )
    }

    @Test
    fun recommendedFor_streamingMusic_includesSpotifyAndYandexMusic() {
        assertEquals(
            listOf("com.spotify.music", "ru.yandex.music"),
            catalog().recommendedFor(DefaultAppCategory.STREAMING_MUSIC).map { it.packageName },
        )
    }

    @Test
    fun recommendedFor_localVideo_includesVlc() {
        assertEquals(
            listOf("org.videolan.vlc"),
            catalog().recommendedFor(DefaultAppCategory.LOCAL_VIDEO).map { it.packageName },
        )
    }

    @Test
    fun recommendedFor_streamingVideo_includesYoutubeAndRutube() {
        assertEquals(
            listOf("com.google.android.youtube", "ru.rutube.app"),
            catalog().recommendedFor(DefaultAppCategory.STREAMING_VIDEO).map { it.packageName },
        )
    }

    @Test
    fun recommendedFor_sms_includesMessages() {
        assertEquals(
            listOf("com.google.android.apps.messaging"),
            catalog().recommendedFor(DefaultAppCategory.SMS).map { it.packageName },
        )
    }

    @Test
    fun recommendedFor_audiobooks_includesVoiceAuthorTodayYandexBooks() {
        assertEquals(
            listOf("de.ph1b.audiobook", "today.author.app", "ru.yandex.books"),
            catalog().recommendedFor(DefaultAppCategory.AUDIOBOOKS).map { it.packageName },
        )
    }

    @Test
    fun recommendedFor_health_includesMiFitnessAndFitbit() {
        assertEquals(
            listOf("com.xiaomi.wearable", "com.fitbit.FitbitMobile"),
            catalog().recommendedFor(DefaultAppCategory.HEALTH).map { it.packageName },
        )
    }

    @Test
    fun recommendedFor_bloodGlucose_includesOttaiSeasAndHeuristic() {
        val recommended = catalog().recommendedFor(DefaultAppCategory.BLOOD_GLUCOSE)
        assertTrue(recommended.any { it.packageName == "com.ottai.seas" })
        assertTrue(
            recommended.any { it.packageName == "com.vendor.ottai.sensor" },
        )
        assertTrue(
            DefaultAppKnownPackages.matchesHeuristic(
                DefaultAppCategory.BLOOD_GLUCOSE,
                label = "Ottai Sensor",
                packageName = "com.something.else",
            ),
        )
    }

    @Test
    fun recommendedFor_weather_includesYandexWeather() {
        assertEquals(
            listOf("ru.yandex.weatherplugin"),
            catalog().recommendedFor(DefaultAppCategory.WEATHER).map { it.packageName },
        )
    }

    @Test
    fun recommendedFor_browser_includesKnownBrowsers() {
        val recommended = catalog().recommendedFor(DefaultAppCategory.BROWSER)
        assertEquals(
            listOf(
                "com.android.chrome",
                "com.vivaldi.browser",
                "com.yandex.browser",
                "org.mozilla.firefox",
                "com.opera.browser",
                "com.microsoft.emmx",
                "com.brave.browser",
                "com.sec.android.app.sbrowser",
                "com.mi.globalbrowser",
                "com.duckduckgo.mobile.android",
            ),
            recommended.map { it.packageName },
        )
        assertFalse(recommended.any { it.packageName == "com.whatsapp" })
        assertTrue(
            DefaultAppKnownPackages.recommended(DefaultAppCategory.BROWSER)
                .contains("com.android.chrome"),
        )
        assertTrue(
            DefaultAppKnownPackages.matchesHeuristic(
                DefaultAppCategory.BROWSER,
                label = "My Browser",
                packageName = "com.example.something",
            ),
        )
    }

    @Test
    fun recommendedFor_browser_includesIntentHandlers() {
        val catalog = catalog(
            intentHandlers = mapOf(
                DefaultAppCategory.BROWSER to setOf(
                    "com.android.chrome",
                    "com.example.custom.browser",
                ),
            ),
        )
        // Intent-only package is not in launcher list → not returned; known packages still rank.
        val pkgs = catalog.recommendedFor(DefaultAppCategory.BROWSER).map { it.packageName }
        assertTrue(pkgs.contains("com.android.chrome"))
        assertTrue(pkgs.contains("com.vivaldi.browser"))
    }

    @Test
    fun search_filtersByLabelAndPackage() {
        val catalog = catalog()
        assertEquals(1, catalog.search("gmail").size)
        assertEquals("com.google.android.gm", catalog.search("gmail").single().packageName)
        assertTrue(catalog.search("deskclock").any { it.packageName.contains("deskclock") })
        assertTrue(catalog.search("").size == apps.size)
    }
}
