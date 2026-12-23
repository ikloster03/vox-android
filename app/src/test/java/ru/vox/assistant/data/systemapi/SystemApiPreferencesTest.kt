package ru.vox.assistant.data.systemapi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemApiPreferencesTest {

    @Test
    fun defaults_allKindsEnabled() {
        val prefs = SystemApiPreferences(InMemorySystemApiKeyValueStore())
        for (kind in SystemApiKind.entries) {
            assertTrue(prefs.isEnabled(kind))
        }
        assertEquals(SystemApiKind.entries.size, prefs.enabled.value.size)
        assertTrue(prefs.enabled.value.values.all { it })
    }

    @Test
    fun setEnabled_false_persistsAndUpdatesFlow() {
        val kv = InMemorySystemApiKeyValueStore()
        val prefs = SystemApiPreferences(kv)
        prefs.setEnabled(SystemApiKind.CONTACTS, false)

        assertFalse(prefs.isEnabled(SystemApiKind.CONTACTS))
        assertEquals(false, prefs.enabled.value[SystemApiKind.CONTACTS])
        assertTrue(prefs.isEnabled(SystemApiKind.SMS))
        assertEquals(false, kv.getBoolean("system_api_contacts_enabled"))
    }

    @Test
    fun setEnabled_true_reenables() {
        val prefs = SystemApiPreferences(InMemorySystemApiKeyValueStore())
        prefs.setEnabled(SystemApiKind.CALENDAR, false)
        prefs.setEnabled(SystemApiKind.CALENDAR, true)
        assertTrue(prefs.isEnabled(SystemApiKind.CALENDAR))
    }

    @Test
    fun reload_readsStoredValues() {
        val kv = InMemorySystemApiKeyValueStore(
            mutableMapOf(
                "system_api_sms_enabled" to false,
                "system_api_media_enabled" to true,
            ),
        )
        val prefs = SystemApiPreferences(kv)
        assertFalse(prefs.isEnabled(SystemApiKind.SMS))
        assertTrue(prefs.isEnabled(SystemApiKind.MEDIA))
        assertTrue(prefs.isEnabled(SystemApiKind.CLOCKS))
    }

    @Test
    fun ids_areStableAndRoundTrip() {
        assertEquals(
            listOf(
                "contacts",
                "calls",
                "sms",
                "calendar",
                "media",
                "clocks",
                "accessibility",
                "app_functions",
            ),
            SystemApiKind.entries.map { it.id },
        )
        for (kind in SystemApiKind.entries) {
            assertEquals(kind, SystemApiKind.fromId(kind.id))
        }
        assertNull(SystemApiKind.fromId("unknown"))
    }
}
