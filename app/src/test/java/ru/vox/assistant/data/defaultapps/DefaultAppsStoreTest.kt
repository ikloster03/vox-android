package ru.vox.assistant.data.defaultapps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultAppsStoreTest {

    @Test
    fun set_and_get_persistsSelection() {
        val store = DefaultAppsStore(InMemoryDefaultAppsKeyValueStore())
        store.set(
            DefaultAppCategory.MESSENGER,
            DefaultAppSelection("org.telegram.messenger", "Telegram"),
        )
        assertEquals(
            DefaultAppSelection("org.telegram.messenger", "Telegram"),
            store.get(DefaultAppCategory.MESSENGER),
        )
        assertEquals(1, store.selections.value.size)
    }

    @Test
    fun clear_removesSelection() {
        val store = DefaultAppsStore(InMemoryDefaultAppsKeyValueStore())
        store.set(
            DefaultAppCategory.CLOCKS,
            DefaultAppSelection("com.google.android.deskclock", "Clock"),
        )
        store.clear(DefaultAppCategory.CLOCKS)
        assertNull(store.get(DefaultAppCategory.CLOCKS))
        assertTrue(store.selections.value.isEmpty())
    }

    @Test
    fun resolve_returnsNullWhenPackageUninstalled() {
        val store = DefaultAppsStore(InMemoryDefaultAppsKeyValueStore())
        store.set(
            DefaultAppCategory.CLOCKS,
            DefaultAppSelection("com.google.android.deskclock", "Clock"),
        )
        assertNull(
            store.resolve(
                DefaultAppCategory.CLOCKS,
                installedPackages = setOf("com.android.chrome"),
            ),
        )
        assertEquals(
            DefaultAppSelection("com.google.android.deskclock", "Clock"),
            store.resolve(
                DefaultAppCategory.CLOCKS,
                installedPackages = setOf("com.google.android.deskclock"),
            ),
        )
    }

    @Test
    fun resolve_clearStale_removesMissingPackage() {
        val store = DefaultAppsStore(InMemoryDefaultAppsKeyValueStore())
        store.set(
            DefaultAppCategory.MAIL,
            DefaultAppSelection("com.google.android.gm", "Gmail"),
        )
        assertNull(
            store.resolve(
                DefaultAppCategory.MAIL,
                installedPackages = emptySet(),
                clearStale = true,
            ),
        )
        assertNull(store.get(DefaultAppCategory.MAIL))
    }

    @Test
    fun promptEntries_includesClocksAndSkipsUninstalled() {
        val store = DefaultAppsStore(InMemoryDefaultAppsKeyValueStore())
        store.set(
            DefaultAppCategory.MESSENGER,
            DefaultAppSelection("org.telegram.messenger", "Telegram"),
        )
        store.set(
            DefaultAppCategory.CLOCKS,
            DefaultAppSelection("com.android.deskclock", "Часы"),
        )
        store.set(
            DefaultAppCategory.MAPS,
            DefaultAppSelection("com.missing.maps", "Gone"),
        )
        val entries = store.promptEntries(
            setOf("org.telegram.messenger", "com.android.deskclock"),
        ) { category -> category.id }
        // Soft-default Tasks/Notes=Vox are always present in prompt entries.
        assertEquals(4, entries.size)
        assertEquals("messenger", entries[0].categoryId)
        assertEquals("tasks", entries[1].categoryId)
        assertEquals(VoxBuiltInApps.PACKAGE_NAME, entries[1].packageName)
        assertEquals("notes", entries[2].categoryId)
        assertEquals(VoxBuiltInApps.PACKAGE_NAME, entries[2].packageName)
        assertEquals("clocks", entries[3].categoryId)
        assertEquals("Часы", entries[3].appLabel)
        assertEquals("clocks", entries[3].categoryLabel)
    }

    @Test
    fun tasksCategory_defaultsToBuiltInVox() {
        val store = DefaultAppsStore(InMemoryDefaultAppsKeyValueStore())
        assertNull(store.stored(DefaultAppCategory.TASKS))
        assertEquals(VoxBuiltInApps.TASKS_DEFAULT, store.get(DefaultAppCategory.TASKS))
        assertEquals(
            VoxBuiltInApps.TASKS_DEFAULT,
            store.resolve(DefaultAppCategory.TASKS, installedPackages = emptySet()),
        )
        store.set(
            DefaultAppCategory.TASKS,
            DefaultAppSelection("com.singularityapp", "Singularity"),
        )
        assertEquals("com.singularityapp", store.get(DefaultAppCategory.TASKS)?.packageName)
        store.clear(DefaultAppCategory.TASKS)
        assertEquals(VoxBuiltInApps.TASKS_DEFAULT, store.get(DefaultAppCategory.TASKS))
    }

    @Test
    fun notesCategory_defaultsToBuiltInVox() {
        val store = DefaultAppsStore(InMemoryDefaultAppsKeyValueStore())
        assertNull(store.stored(DefaultAppCategory.NOTES))
        assertEquals(VoxBuiltInApps.NOTES_DEFAULT, store.get(DefaultAppCategory.NOTES))
        assertEquals(
            VoxBuiltInApps.NOTES_DEFAULT,
            store.resolve(DefaultAppCategory.NOTES, installedPackages = emptySet()),
        )
        store.set(
            DefaultAppCategory.NOTES,
            DefaultAppSelection("com.evernote", "Evernote"),
        )
        assertEquals("com.evernote", store.get(DefaultAppCategory.NOTES)?.packageName)
        store.clear(DefaultAppCategory.NOTES)
        assertEquals(VoxBuiltInApps.NOTES_DEFAULT, store.get(DefaultAppCategory.NOTES))
    }

    @Test
    fun allCategories_areDefinedIncludingClocks() {
        assertTrue(DefaultAppCategory.entries.any { it == DefaultAppCategory.CLOCKS })
        assertEquals("clocks", DefaultAppCategory.CLOCKS.id)
        assertTrue(DefaultAppCategory.CLOCKS.labelRes != 0)
        assertEquals(DefaultAppCategory.CLOCKS, DefaultAppCategory.fromId("clocks"))
    }

    @Test
    fun extendedCategories_persistAndResolveById() {
        val store = DefaultAppsStore(InMemoryDefaultAppsKeyValueStore())
        val cases = listOf(
            DefaultAppCategory.LOCAL_MUSIC to DefaultAppSelection("org.videolan.vlc", "VLC"),
            DefaultAppCategory.STREAMING_MUSIC to DefaultAppSelection("com.spotify.music", "Spotify"),
            DefaultAppCategory.LOCAL_VIDEO to DefaultAppSelection("org.videolan.vlc", "VLC"),
            DefaultAppCategory.STREAMING_VIDEO to DefaultAppSelection("com.google.android.youtube", "YouTube"),
            DefaultAppCategory.SMS to DefaultAppSelection("com.google.android.apps.messaging", "Messages"),
            DefaultAppCategory.AUDIOBOOKS to DefaultAppSelection("de.ph1b.audiobook", "Voice"),
            DefaultAppCategory.HEALTH to DefaultAppSelection("com.xiaomi.wearable", "Mi Fitness"),
            DefaultAppCategory.BLOOD_GLUCOSE to DefaultAppSelection("com.ottai.cgm", "Ottai"),
            DefaultAppCategory.WEATHER to DefaultAppSelection("ru.yandex.weatherplugin", "Яндекс Погода"),
        )
        for ((category, selection) in cases) {
            store.set(category, selection)
            assertEquals(selection, store.get(category))
            assertEquals(category, DefaultAppCategory.fromId(category.id))
        }
        assertEquals(18, DefaultAppCategory.entries.size)
        assertEquals(18, DefaultAppCategoryGroup.orderedCategories.size)
        assertEquals(
            setOf(
                DefaultAppCategory.MESSENGER,
                DefaultAppCategory.SMS,
                DefaultAppCategory.MAIL,
                DefaultAppCategory.CALLS_CONTACTS,
                DefaultAppCategory.BROWSER,
            ),
            DefaultAppCategoryGroup.COMMUNICATION.categories.toSet(),
        )
    }

    @Test
    fun browserCategory_persistsAndResolvesById() {
        val store = DefaultAppsStore(InMemoryDefaultAppsKeyValueStore())
        val selection = DefaultAppSelection("com.android.chrome", "Chrome")
        store.set(DefaultAppCategory.BROWSER, selection)
        assertEquals(selection, store.get(DefaultAppCategory.BROWSER))
        assertEquals(DefaultAppCategory.BROWSER, DefaultAppCategory.fromId("browser"))
        assertEquals("browser", DefaultAppCategory.BROWSER.id)
        assertTrue(DefaultAppCategory.BROWSER.labelRes != 0)
        assertEquals(
            selection,
            store.resolve(
                DefaultAppCategory.BROWSER,
                installedPackages = setOf("com.android.chrome"),
            ),
        )
        assertNull(
            store.resolve(
                DefaultAppCategory.BROWSER,
                installedPackages = setOf("org.mozilla.firefox"),
            ),
        )
    }

    @Test
    fun legacyStoredIds_stillLoadAfterExtendedCategories() {
        val kv = InMemoryDefaultAppsKeyValueStore(
            mutableMapOf(
                "default_app_messenger_pkg" to "org.telegram.messenger",
                "default_app_messenger_label" to "Telegram",
                "default_app_clocks_pkg" to "com.android.deskclock",
                "default_app_clocks_label" to "Часы",
                "default_app_maps_pkg" to "com.google.android.apps.maps",
                "default_app_maps_label" to "Maps",
            ),
        )
        val store = DefaultAppsStore(kv)
        assertEquals("org.telegram.messenger", store.get(DefaultAppCategory.MESSENGER)?.packageName)
        assertEquals("com.android.deskclock", store.get(DefaultAppCategory.CLOCKS)?.packageName)
        assertEquals("com.google.android.apps.maps", store.get(DefaultAppCategory.MAPS)?.packageName)
        assertNull(store.get(DefaultAppCategory.LOCAL_MUSIC))
        // Unset TASKS/NOTES still soft-default to Vox.
        assertEquals(VoxBuiltInApps.PACKAGE_NAME, store.get(DefaultAppCategory.TASKS)?.packageName)
        assertEquals(VoxBuiltInApps.PACKAGE_NAME, store.get(DefaultAppCategory.NOTES)?.packageName)
    }
}
