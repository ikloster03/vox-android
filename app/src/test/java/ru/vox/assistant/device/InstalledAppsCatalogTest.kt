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
        CatalogApp("Gmail", "com.google.android.gm"),
        CatalogApp("Clock", "com.google.android.deskclock"),
        CatalogApp("DeskClock", "com.android.deskclock"),
        CatalogApp("Samsung Clock", "com.sec.android.app.clockpackage"),
        CatalogApp("Keep", "com.google.android.keep"),
        CatalogApp("Maps", "com.google.android.apps.maps"),
        CatalogApp("Todoist", "com.todoist"),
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
            listOf("org.telegram.messenger", "com.whatsapp"),
            recommended.map { it.packageName },
        )
        assertFalse(recommended.any { it.packageName == "com.android.chrome" })
    }

    @Test
    fun recommendedFor_clocks_includesKnownAndIntentHandlers() {
        val catalog = catalog(
            intentHandlers = mapOf(
                DefaultAppCategory.CLOCKS to setOf("com.google.android.deskclock", "com.example.thirdparty.clock"),
            ),
        )
        // thirdparty not in launcher list → ignored; known deskclock packages present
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
            listOf("com.google.android.keep"),
            catalog.recommendedFor(DefaultAppCategory.NOTES).map { it.packageName },
        )
        assertEquals(
            listOf("com.todoist"),
            catalog.recommendedFor(DefaultAppCategory.TASKS).map { it.packageName },
        )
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
