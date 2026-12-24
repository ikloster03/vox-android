package ru.vox.feature.a11y

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Pure geometry helpers for the DroidPod-style action overlay:
 * rounded-perimeter arc length, shimmer head, and status-pill dodge.
 */
object ActionOverlayGeometry {
    const val SHIMMER_PERIOD_MS = 3200L
    const val SHIMMER_SPAN = 0.15f
    const val HEAD_SOFT = 0.20f
    const val TAIL_FROM = 0.42f
    const val FALLBACK_CORNER_DP = 16f
    const val CORE_DP = 2.75f
    const val HALO_DP = 18f
    const val HALO_HI_DP = 22f
    const val LABEL_CLEAR_DP = 28f
    const val LABEL_LIFT_MAX_DP = 140f
    const val PILL_HEIGHT_DP = 32f
    const val PILL_BOTTOM_GAP_DP = 14f
    const val PILL_SIDE_MARGIN_DP = 48f
    const val PILL_MAX_WIDTH_DP = 300f
    const val PILL_MIN_EDGE_DP = 8f
    const val PILL_TOP_GAP_DP = 10f

    const val LABEL_BOTTOM = 0
    const val LABEL_LIFTED = 1
    const val LABEL_TOP = 2

    data class PerimeterLayout(
        /** TL, TR, BR, BL corner radii used for measuring (never below halo). */
        val pRadii: FloatArray,
        /** Where top/right/bottom/left straight runs begin along the outline. */
        val edgeStart: FloatArray,
        /** Where TR/BR/BL/TL corner arcs begin along the outline. */
        val arcStart: FloatArray,
        val perimeter: Float,
        /** Shimmer head origin (top-centre, clockwise from end of TL corner). */
        val headOrigin: Float,
    )

    data class PillLayout(
        val left: Float,
        val width: Float,
        val height: Float,
        val bottomTop: Float,
        val topTop: Float,
    )

    data class PillDodge(
        val mode: Int,
        val lift: Float,
    )

    /**
     * Builds arc-length layout for a rounded rectangle outline.
     * [radii] = TL, TR, BR, BL physical corner radii in px.
     */
    fun buildPerimeter(
        width: Float,
        height: Float,
        radii: FloatArray,
        haloPx: Float,
    ): PerimeterLayout {
        require(radii.size >= 4)
        val w = max(1f, width)
        val h = max(1f, height)
        val pRadii = FloatArray(4) { i ->
            max(haloPx, max(0f, radii[i])).coerceAtMost(min(w, h) / 2f)
        }
        val edgeStart = FloatArray(4)
        val arcStart = FloatArray(4)
        var s = 0f
        // Clockwise from end of top-left corner (start of top straight edge).
        edgeStart[0] = s
        s += max(0f, w - pRadii[0] - pRadii[1])
        arcStart[0] = s
        s += (PI.toFloat() / 2f) * pRadii[1]
        edgeStart[1] = s
        s += max(0f, h - pRadii[1] - pRadii[2])
        arcStart[1] = s
        s += (PI.toFloat() / 2f) * pRadii[2]
        edgeStart[2] = s
        s += max(0f, w - pRadii[2] - pRadii[3])
        arcStart[2] = s
        s += (PI.toFloat() / 2f) * pRadii[3]
        edgeStart[3] = s
        s += max(0f, h - pRadii[3] - pRadii[0])
        arcStart[3] = s
        s += (PI.toFloat() / 2f) * pRadii[0]
        val perimeter = max(1f, s)
        val headOrigin = w / 2f - pRadii[0]
        return PerimeterLayout(
            pRadii = pRadii,
            edgeStart = edgeStart,
            arcStart = arcStart,
            perimeter = perimeter,
            headOrigin = headOrigin,
        )
    }

    /** Highlight brightness at distance-behind-head share [c] of the shimmer span. */
    fun highlightAt(c: Float): Float {
        if (c <= 0f || c >= 1f) return 0f
        return smooth(c / HEAD_SOFT) * (1f - smooth((c - TAIL_FROM) / (1f - TAIL_FROM)))
    }

    /**
     * Clockwise shimmer head position along the perimeter for [elapsedMs] since show.
     */
    fun shimmerHead(elapsedMs: Long, perimeter: Float, headOrigin: Float): Float {
        val period = SHIMMER_PERIOD_MS.coerceAtLeast(1L)
        val lap = ((elapsedMs % period).toFloat() / period.toFloat()).coerceIn(0f, 1f)
        val head = headOrigin + lap * perimeter
        return positiveMod(head, perimeter)
    }

    fun clampCornerRadii(
        raw: FloatArray,
        width: Float,
        height: Float,
        fallbackPx: Float,
    ): FloatArray {
        val fb = max(0f, fallbackPx)
        val out = FloatArray(4)
        var any = false
        for (i in 0 until 4) {
            val v = if (i < raw.size) max(0f, raw[i]) else 0f
            out[i] = v
            any = any || v > 0f
        }
        if (!any) {
            for (i in 0 until 4) out[i] = fb
        }
        val maxR = min(width, height) / 2f
        for (i in 0 until 4) out[i] = out[i].coerceAtMost(maxR)
        return out
    }

    fun layoutPill(
        screenW: Float,
        screenH: Float,
        pillWidth: Float,
        density: Float,
        insetTop: Float,
        insetBottom: Float,
    ): PillLayout {
        val d = density.coerceAtLeast(0.5f)
        val height = PILL_HEIGHT_DP * d
        // Pre-layout / tiny windows (HighlightView property init uses 1×1) can make
        // max < min — coerceIn would throw IllegalArgumentException on HyperOS.
        val minW = PILL_MIN_EDGE_DP * d
        val maxW = max(
            minW,
            min(max(0f, screenW) - PILL_SIDE_MARGIN_DP * d, PILL_MAX_WIDTH_DP * d),
        )
        val width = safeCoerceIn(pillWidth, minW, maxW)
        val safeScreenW = max(1f, screenW)
        val safeScreenH = max(1f, screenH)
        val left = max(PILL_MIN_EDGE_DP * d, (safeScreenW - width) / 2f)
        val bottom = safeScreenH - max(insetBottom, PILL_MIN_EDGE_DP * d) - PILL_BOTTOM_GAP_DP * d
        val bottomTop = bottom - height
        val topTop = max(0f, insetTop) + PILL_TOP_GAP_DP * d
        return PillLayout(
            left = left,
            width = width,
            height = height,
            bottomTop = bottomTop,
            topTop = topTop,
        )
    }

    /**
     * Like [Float.coerceIn] but never throws when [maximum] < [minimum]
     * (empty range on tiny / pre-layout overlay sizes). Prefers [minimum]
     * when the range is inverted — matches pill “at least min edge” intent.
     */
    fun safeCoerceIn(value: Float, minimum: Float, maximum: Float): Float {
        if (maximum < minimum) return minimum
        return value.coerceIn(minimum, maximum)
    }

    /**
     * Chooses pill resting place so it does not cover [target].
     * [target] is in the same coordinate space as the pill (overlay/view coords).
     */
    fun resolvePillDodge(
        pill: PillLayout,
        targetLeft: Float,
        targetTop: Float,
        targetRight: Float,
        targetBottom: Float,
        density: Float,
    ): PillDodge {
        val d = density.coerceAtLeast(0.5f)
        val clear = LABEL_CLEAR_DP * d
        val liftMax = LABEL_LIFT_MAX_DP * d
        val bottomRectTop = pill.bottomTop
        val bottomRectBottom = pill.bottomTop + pill.height
        if (!rectsNear(
                pill.left,
                bottomRectTop,
                pill.left + pill.width,
                bottomRectBottom,
                targetLeft,
                targetTop,
                targetRight,
                targetBottom,
                clear,
            )
        ) {
            return PillDodge(LABEL_BOTTOM, 0f)
        }
        val lift = bottomRectBottom - (targetTop - clear - 1f)
        if (lift in 0f..liftMax) {
            val liftedTop = bottomRectTop - lift
            val liftedBottom = liftedTop + pill.height
            if (!rectsNear(
                    pill.left,
                    liftedTop,
                    pill.left + pill.width,
                    liftedBottom,
                    targetLeft,
                    targetTop,
                    targetRight,
                    targetBottom,
                    clear,
                )
            ) {
                return PillDodge(LABEL_LIFTED, lift)
            }
        }
        val topBottom = pill.topTop + pill.height
        if (!rectsNear(
                pill.left,
                pill.topTop,
                pill.left + pill.width,
                topBottom,
                targetLeft,
                targetTop,
                targetRight,
                targetBottom,
                clear,
            )
        ) {
            return PillDodge(LABEL_TOP, 0f)
        }
        // Nowhere clear — stay at bottom rather than covering an unknown area twice.
        return PillDodge(LABEL_BOTTOM, 0f)
    }

    fun pillRestTop(pill: PillLayout, mode: Int, lift: Float): Float =
        when (mode) {
            LABEL_TOP -> pill.topTop
            LABEL_LIFTED -> pill.bottomTop - lift
            else -> pill.bottomTop
        }

    fun maxPillWidthPx(screenW: Float, density: Float): Float {
        val d = density.coerceAtLeast(0.5f)
        val raw = min(max(0f, screenW) - PILL_SIDE_MARGIN_DP * d, PILL_MAX_WIDTH_DP * d)
        return max(PILL_MIN_EDGE_DP * d, raw)
    }

    fun clampFontScale(scale: Float): Float = scale.coerceIn(0.85f, 1.3f)

    fun smooth(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }

    fun positiveMod(value: Float, modulus: Float): Float {
        if (modulus <= 0f) return 0f
        var v = value % modulus
        if (v < 0f) v += modulus
        return v
    }

    private fun rectsNear(
        aL: Float,
        aT: Float,
        aR: Float,
        aB: Float,
        bL: Float,
        bT: Float,
        bR: Float,
        bB: Float,
        pad: Float,
    ): Boolean {
        if (bR <= bL || bB <= bT) return false
        return aL - pad < bR && aR + pad > bL && aT - pad < bB && aB + pad > bT
    }

    fun approxEqual(a: Float, b: Float, eps: Float = 0.5f): Boolean = abs(a - b) <= eps
}
