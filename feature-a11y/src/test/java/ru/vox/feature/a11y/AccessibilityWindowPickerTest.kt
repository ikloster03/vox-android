package ru.vox.feature.a11y

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AccessibilityWindowPickerTest {

    @Test
    fun skipsOwnPackageAndPrefersApplicationUnderOverlay() {
        val picked = AccessibilityWindowPicker.pickBest(
            listOf(
                AccessibilityWindowPicker.Candidate(
                    id = 1,
                    type = AccessibilityWindowPicker.TYPE_APPLICATION,
                    layer = 10,
                    packageName = "ru.vox.assistant",
                    hasContent = true,
                ),
                AccessibilityWindowPicker.Candidate(
                    id = 2,
                    type = AccessibilityWindowPicker.TYPE_APPLICATION,
                    layer = 5,
                    packageName = "com.miui.weather2",
                    hasContent = true,
                ),
                AccessibilityWindowPicker.Candidate(
                    id = 3,
                    type = AccessibilityWindowPicker.TYPE_SYSTEM,
                    layer = 20,
                    packageName = "com.android.systemui",
                    hasContent = true,
                ),
            ),
        )
        assertEquals(2, picked?.id)
        assertEquals("com.miui.weather2", picked?.packageName)
    }

    @Test
    fun prefersWindowWithContentWhenSameType() {
        val picked = AccessibilityWindowPicker.pickBest(
            listOf(
                AccessibilityWindowPicker.Candidate(
                    id = 1,
                    type = AccessibilityWindowPicker.TYPE_APPLICATION,
                    layer = 8,
                    packageName = "org.telegram.messenger.web",
                    hasContent = false,
                ),
                AccessibilityWindowPicker.Candidate(
                    id = 2,
                    type = AccessibilityWindowPicker.TYPE_APPLICATION,
                    layer = 7,
                    packageName = "com.miui.weather2",
                    hasContent = true,
                ),
            ),
        )
        assertEquals(2, picked?.id)
    }

    @Test
    fun higherLayerWinsAmongApplicationWindows() {
        val picked = AccessibilityWindowPicker.pickBest(
            listOf(
                AccessibilityWindowPicker.Candidate(
                    id = 1,
                    type = AccessibilityWindowPicker.TYPE_APPLICATION,
                    layer = 3,
                    packageName = "com.android.settings",
                ),
                AccessibilityWindowPicker.Candidate(
                    id = 2,
                    type = AccessibilityWindowPicker.TYPE_APPLICATION,
                    layer = 9,
                    packageName = "org.telegram.messenger",
                ),
            ),
        )
        assertEquals(2, picked?.id)
    }

    @Test
    fun returnsNullWhenOnlyOwnPackagePresent() {
        assertNull(
            AccessibilityWindowPicker.pickBest(
                listOf(
                    AccessibilityWindowPicker.Candidate(
                        id = 1,
                        type = AccessibilityWindowPicker.TYPE_APPLICATION,
                        layer = 1,
                        packageName = "ru.vox.assistant",
                    ),
                ),
            ),
        )
    }

    @Test
    fun prefersApplicationOverShallowMiuiSystemIsland() {
        val picked = AccessibilityWindowPicker.pickBest(
            listOf(
                AccessibilityWindowPicker.Candidate(
                    id = 1,
                    type = AccessibilityWindowPicker.TYPE_APPLICATION,
                    layer = 40,
                    packageName = "miui.systemui.plugin",
                    hasContent = true,
                    nodeCountHint = 3,
                ),
                AccessibilityWindowPicker.Candidate(
                    id = 2,
                    type = AccessibilityWindowPicker.TYPE_APPLICATION,
                    layer = 5,
                    packageName = "com.miui.home",
                    hasContent = true,
                    nodeCountHint = 48,
                ),
                AccessibilityWindowPicker.Candidate(
                    id = 3,
                    type = AccessibilityWindowPicker.TYPE_SYSTEM,
                    layer = 30,
                    packageName = "com.android.systemui",
                    hasContent = true,
                    nodeCountHint = 2,
                ),
                AccessibilityWindowPicker.Candidate(
                    id = 4,
                    type = AccessibilityWindowPicker.TYPE_ACCESSIBILITY_OVERLAY,
                    layer = 50,
                    packageName = "ru.vox.assistant",
                    hasContent = true,
                    nodeCountHint = 6,
                ),
            ),
        )
        assertEquals(2, picked?.id)
        assertEquals("com.miui.home", picked?.packageName)
    }

    @Test
    fun fallsBackToShallowIslandWhenNoRicherWindow() {
        val picked = AccessibilityWindowPicker.pickBest(
            listOf(
                AccessibilityWindowPicker.Candidate(
                    id = 1,
                    type = AccessibilityWindowPicker.TYPE_APPLICATION,
                    layer = 10,
                    packageName = "miui.systemui.plugin",
                    hasContent = true,
                    nodeCountHint = 3,
                ),
            ),
        )
        assertEquals(1, picked?.id)
        assertEquals("miui.systemui.plugin", picked?.packageName)
    }
}
