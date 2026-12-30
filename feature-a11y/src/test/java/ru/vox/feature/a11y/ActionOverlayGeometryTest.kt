package ru.vox.feature.a11y

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.PI

class ActionOverlayGeometryTest {
    @Test
    fun buildPerimeter_matchesStraightEdgesPlusQuarterCircles() {
        val w = 400f
        val h = 800f
        val r = 40f
        val layout = ActionOverlayGeometry.buildPerimeter(
            width = w,
            height = h,
            radii = floatArrayOf(r, r, r, r),
            haloPx = 18f,
        )
        // Measuring radii are max(halo, physical) → 40.
        val expected =
            2f * (w - 2f * r) + 2f * (h - 2f * r) + 2f * PI.toFloat() * r
        assertEquals(expected, layout.perimeter, 0.5f)
        assertTrue(layout.headOrigin > 0f)
        assertEquals(0f, layout.edgeStart[0], 0.01f)
    }

    @Test
    fun shimmerHead_advancesConstantArcLength_fullLapInPeriod() {
        val layout = ActionOverlayGeometry.buildPerimeter(
            width = 360f,
            height = 720f,
            radii = floatArrayOf(24f, 24f, 24f, 24f),
            haloPx = 18f,
        )
        val start = ActionOverlayGeometry.shimmerHead(0L, layout.perimeter, layout.headOrigin)
        val mid = ActionOverlayGeometry.shimmerHead(
            ActionOverlayGeometry.SHIMMER_PERIOD_MS / 2,
            layout.perimeter,
            layout.headOrigin,
        )
        val end = ActionOverlayGeometry.shimmerHead(
            ActionOverlayGeometry.SHIMMER_PERIOD_MS,
            layout.perimeter,
            layout.headOrigin,
        )
        assertEquals(start, end, 0.5f)
        val halfExpected = ActionOverlayGeometry.positiveMod(
            layout.headOrigin + 0.5f * layout.perimeter,
            layout.perimeter,
        )
        assertEquals(halfExpected, mid, 0.5f)
        // Midpoint is about half a lap away from start.
        val dist = ActionOverlayGeometry.positiveMod(mid - start, layout.perimeter)
        assertEquals(layout.perimeter / 2f, dist, 1f)
    }

    @Test
    fun highlightAt_smoothHeadAndTail() {
        assertEquals(0f, ActionOverlayGeometry.highlightAt(0f), 0.001f)
        assertEquals(0f, ActionOverlayGeometry.highlightAt(1f), 0.001f)
        assertTrue(ActionOverlayGeometry.highlightAt(0.3f) > 0.5f)
        assertTrue(ActionOverlayGeometry.highlightAt(0.1f) < ActionOverlayGeometry.highlightAt(0.3f))
        assertTrue(ActionOverlayGeometry.highlightAt(0.9f) < ActionOverlayGeometry.highlightAt(0.5f))
    }

    @Test
    fun clampCornerRadii_usesFallbackWhenZero() {
        val fb = 32f
        val out = ActionOverlayGeometry.clampCornerRadii(
            raw = floatArrayOf(0f, 0f, 0f, 0f),
            width = 400f,
            height = 800f,
            fallbackPx = fb,
        )
        assertEquals(fb, out[0], 0.01f)
        assertEquals(fb, out[3], 0.01f)
    }

    @Test
    fun pillDodge_liftsWhenTargetOverlapsBottom() {
        val density = 2f
        val pill = ActionOverlayGeometry.layoutPill(
            screenW = 1080f,
            screenH = 2400f,
            pillWidth = 400f,
            density = density,
            insetTop = 80f,
            insetBottom = 120f,
        )
        // Target sitting on the bottom pill.
        val dodge = ActionOverlayGeometry.resolvePillDodge(
            pill = pill,
            targetLeft = pill.left,
            targetTop = pill.bottomTop,
            targetRight = pill.left + pill.width,
            targetBottom = pill.bottomTop + pill.height,
            density = density,
        )
        assertTrue(
            dodge.mode == ActionOverlayGeometry.LABEL_LIFTED ||
                dodge.mode == ActionOverlayGeometry.LABEL_TOP,
        )
        if (dodge.mode == ActionOverlayGeometry.LABEL_LIFTED) {
            assertTrue(dodge.lift > 0f)
        }
    }

    @Test
    fun pillDodge_staysBottomWhenTargetClear() {
        val density = 3f
        val pill = ActionOverlayGeometry.layoutPill(
            screenW = 1080f,
            screenH = 2400f,
            pillWidth = 360f,
            density = density,
            insetTop = 90f,
            insetBottom = 100f,
        )
        val dodge = ActionOverlayGeometry.resolvePillDodge(
            pill = pill,
            targetLeft = 100f,
            targetTop = 400f,
            targetRight = 300f,
            targetBottom = 500f,
            density = density,
        )
        assertEquals(ActionOverlayGeometry.LABEL_BOTTOM, dodge.mode)
        assertEquals(0f, dodge.lift, 0.01f)
    }

    @Test
    fun pillDodge_movesTopWhenLargeBottomOverlap() {
        val density = 2.75f
        val pill = ActionOverlayGeometry.layoutPill(
            screenW = 1080f,
            screenH = 2340f,
            pillWidth = 500f,
            density = density,
            insetTop = 100f,
            insetBottom = 80f,
        )
        // Huge target covering most of the lower half — lift would exceed max.
        val dodge = ActionOverlayGeometry.resolvePillDodge(
            pill = pill,
            targetLeft = 0f,
            targetTop = pill.bottomTop - 400f,
            targetRight = 1080f,
            targetBottom = 2340f,
            density = density,
        )
        assertEquals(ActionOverlayGeometry.LABEL_TOP, dodge.mode)
        val top = ActionOverlayGeometry.pillRestTop(pill, dodge.mode, dodge.lift)
        assertEquals(pill.topTop, top, 0.01f)
    }

    @Test
    fun fontScale_clampedAndMaxPillWidth() {
        assertEquals(0.85f, ActionOverlayGeometry.clampFontScale(0.5f), 0.001f)
        assertEquals(1.3f, ActionOverlayGeometry.clampFontScale(2f), 0.001f)
        assertEquals(1.0f, ActionOverlayGeometry.clampFontScale(1f), 0.001f)
        val maxW = ActionOverlayGeometry.maxPillWidthPx(1080f, 3f)
        assertEquals(minOf(1080f - 48f * 3f, 300f * 3f), maxW, 0.01f)
        assertFalse(abs(maxW) < 1f)
    }

    @Test
    fun layoutPill_preLayoutTinyScreen_doesNotThrowEmptyCoerceRange() {
        // Live HyperOS regression: density≈3.25, screenW=1 → max=-155 < min=26.
        val density = 3.25f
        val pill = ActionOverlayGeometry.layoutPill(
            screenW = 1f,
            screenH = 1f,
            pillWidth = 1f,
            density = density,
            insetTop = 0f,
            insetBottom = 0f,
        )
        assertTrue(pill.width > 0f)
        assertTrue(pill.height > 0f)
        assertFalse(pill.width.isNaN())
    }

    @Test
    fun layoutPill_zeroSize_returnsFiniteSafeLayout() {
        val pill = ActionOverlayGeometry.layoutPill(
            screenW = 0f,
            screenH = 0f,
            pillWidth = 0f,
            density = 2.75f,
            insetTop = 100f,
            insetBottom = 80f,
        )
        assertTrue(pill.width >= ActionOverlayGeometry.PILL_MIN_EDGE_DP * 2.75f - 0.01f)
        assertTrue(pill.height > 0f)
    }

    @Test
    fun safeCoerceIn_swapsWhenMaxLessThanMin() {
        // Exact live exception numbers from Vox 0.22.1 diagnostics.
        val value = ActionOverlayGeometry.safeCoerceIn(1f, minimum = 26.0f, maximum = -155.0f)
        assertEquals(26.0f, value, 0.01f)
        assertEquals(5f, ActionOverlayGeometry.safeCoerceIn(5f, 0f, 10f), 0.01f)
    }
}
