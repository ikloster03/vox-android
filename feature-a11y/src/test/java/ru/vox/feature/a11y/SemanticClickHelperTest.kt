package ru.vox.feature.a11y

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SemanticClickHelperTest {

    @Test
    fun validBounds_requirePositiveArea() {
        assertTrue(SemanticClickHelper.isValidTapBounds(10, 20, 110, 80))
        assertFalse(SemanticClickHelper.isValidTapBounds(10, 20, 10, 80))
        assertFalse(SemanticClickHelper.isValidTapBounds(0, 0, 0, 0))
        assertFalse(SemanticClickHelper.isValidTapBounds(5, 5, 6, 5))
    }

    @Test
    fun tapCenter_isMidpoint() {
        assertEquals(60f, SemanticClickHelper.tapCenterX(20, 100), 0.01f)
        assertEquals(50f, SemanticClickHelper.tapCenterY(20, 80), 0.01f)
    }

    @Test
    fun tooBroadParents_areRejected() {
        assertTrue(SemanticClickHelper.isTooBroadClickTarget("androidx.recyclerview.widget.RecyclerView"))
        assertTrue(SemanticClickHelper.isTooBroadClickTarget("android.widget.ListView"))
        assertTrue(SemanticClickHelper.isTooBroadClickTarget("android.widget.ScrollView"))
        assertFalse(SemanticClickHelper.isTooBroadClickTarget("android.view.ViewGroup"))
        assertFalse(SemanticClickHelper.isTooBroadClickTarget("org.telegram.ui.Cells.ProfileSearchCell"))
    }

    @Test
    fun parentWalk_stopsAtMaxDepthOrBroadClass() {
        assertTrue(SemanticClickHelper.shouldContinueParentWalk(0, "android.view.ViewGroup"))
        assertTrue(SemanticClickHelper.shouldContinueParentWalk(5, "android.view.ViewGroup"))
        assertFalse(SemanticClickHelper.shouldContinueParentWalk(6, "android.view.ViewGroup"))
        assertFalse(
            SemanticClickHelper.shouldContinueParentWalk(
                1,
                "androidx.recyclerview.widget.RecyclerView",
            ),
        )
    }

    @Test
    fun tapDuration_isShortClick() {
        assertTrue(SemanticClickHelper.TAP_DURATION_MS in 40L..80L)
    }

    @Test
    fun accessibilityConfig_enablesGestures() {
        val xml = File("src/main/res/xml/vox_accessibility_service.xml")
        assertTrue("Missing ${xml.absolutePath}", xml.isFile)
        val text = xml.readText()
        assertTrue(
            "canPerformGestures must be true for dispatchGesture fallback",
            text.contains("""android:canPerformGestures="true""""),
        )
        assertFalse(text.contains("""android:canPerformGestures="false""""))
    }
}
