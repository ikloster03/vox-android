package ru.vox.assistant.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceTest {
    @Test
    fun newOrUnknownPreferencesFollowSystem() {
        for (value in listOf(null, "obsolete", "SYSTEM")) {
            assertTrue(Appearance.restore(value).isDark(true))
            assertFalse(Appearance.restore(value).isDark(false))
        }
    }

    @Test
    fun persistedOverridesIgnoreDeviceTheme() {
        for (systemDark in listOf(false, true)) {
            assertTrue(Appearance.restore("DARK").isDark(systemDark))
            assertFalse(Appearance.restore("LIGHT").isDark(systemDark))
        }
        Appearance.entries.forEach { assertEquals(it, Appearance.restore(it.name)) }
    }
}
