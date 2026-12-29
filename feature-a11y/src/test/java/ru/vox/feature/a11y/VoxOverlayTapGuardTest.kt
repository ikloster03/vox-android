package ru.vox.feature.a11y

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoxOverlayTapGuardTest {

    @Test
    fun ownPackage_isExcludedFromReadScreenAndTaps() {
        assertTrue(
            VoxOverlayTapGuard.isExcludedWindow(
                packageName = VoxAccessibilityService.OWN_PACKAGE,
                windowTitle = null,
            ),
        )
        assertTrue(
            VoxOverlayTapGuard.isExcludedTapTarget(
                packageName = VoxAccessibilityService.OWN_PACKAGE,
                windowTitle = null,
                contentDescription = null,
            ),
        )
    }

    @Test
    fun stopAndHighlightTitles_areExcluded() {
        assertTrue(
            VoxOverlayTapGuard.isExcludedWindow(
                packageName = "org.telegram.messenger",
                windowTitle = "VoxActionStop",
            ),
        )
        assertTrue(
            VoxOverlayTapGuard.isExcludedWindow(
                packageName = "org.telegram.messenger",
                windowTitle = "VoxActionHighlight",
            ),
        )
        assertFalse(
            VoxOverlayTapGuard.isExcludedWindow(
                packageName = "org.telegram.messenger",
                windowTitle = "Telegram",
            ),
        )
    }

    @Test
    fun stopContentDescription_isExcludedTapTarget() {
        assertTrue(
            VoxOverlayTapGuard.isExcludedTapTarget(
                packageName = "org.telegram.messenger",
                windowTitle = null,
                contentDescription = "Остановить агента",
            ),
        )
        assertTrue(
            VoxOverlayTapGuard.isExcludedTapTarget(
                packageName = "org.telegram.messenger",
                windowTitle = null,
                contentDescription = "Stop agent",
            ),
        )
        assertFalse(
            VoxOverlayTapGuard.isExcludedTapTarget(
                packageName = "org.telegram.messenger",
                windowTitle = null,
                contentDescription = "Send",
            ),
        )
    }
}
