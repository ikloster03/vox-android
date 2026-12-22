package ru.vox.feature.a11y

/**
 * Pure rematch rules for locating a [ScreenDistiller.DistilledNode] in a live
 * accessibility tree. Distillation stores [ScreenDistiller.NodeSnapshot.spokenText]
 * in `text`, so rematch MUST compare spoken labels — not raw `AccessibilityNodeInfo.text`.
 */
object NodeRematchPolicy {

    /** Pixel slack when matching geometric bounds across two snapshots. */
    const val BOUNDS_TOLERANCE_PX = 8

    fun labelsMatch(
        liveSpoken: String?,
        liveContentDescription: String?,
        liveClassSimple: String?,
        liveViewIdSimple: String?,
        liveClickable: Boolean,
        liveEditable: Boolean,
        target: ScreenDistiller.DistilledNode,
    ): Boolean =
        liveSpoken == target.text &&
            liveContentDescription == target.desc &&
            liveClassSimple == target.cls &&
            liveViewIdSimple == target.viewId &&
            liveClickable == target.clickable &&
            liveEditable == target.editable

    fun boundsMatch(
        liveLeft: Int,
        liveTop: Int,
        liveRight: Int,
        liveBottom: Int,
        target: ScreenDistiller.DistilledNode,
        tolerancePx: Int = BOUNDS_TOLERANCE_PX,
    ): Boolean {
        val tl = target.left ?: return false
        val tt = target.top ?: return false
        val tr = target.right ?: return false
        val tb = target.bottom ?: return false
        if (!SemanticClickHelper.isValidTapBounds(tl, tt, tr, tb)) return false
        if (!SemanticClickHelper.isValidTapBounds(liveLeft, liveTop, liveRight, liveBottom)) {
            return false
        }
        return kotlin.math.abs(liveLeft - tl) <= tolerancePx &&
            kotlin.math.abs(liveTop - tt) <= tolerancePx &&
            kotlin.math.abs(liveRight - tr) <= tolerancePx &&
            kotlin.math.abs(liveBottom - tb) <= tolerancePx
    }

    /**
     * Prefer exact label match; fall back to class/viewId/flags + bounds when labels drift
     * (Telegram mic↔Send animation often changes contentDescription between snapshots).
     */
    fun matches(
        liveSpoken: String?,
        liveContentDescription: String?,
        liveClassSimple: String?,
        liveViewIdSimple: String?,
        liveClickable: Boolean,
        liveEditable: Boolean,
        liveLeft: Int,
        liveTop: Int,
        liveRight: Int,
        liveBottom: Int,
        target: ScreenDistiller.DistilledNode,
    ): Boolean {
        if (
            labelsMatch(
                liveSpoken,
                liveContentDescription,
                liveClassSimple,
                liveViewIdSimple,
                liveClickable,
                liveEditable,
                target,
            )
        ) {
            return true
        }
        // Soft match: same role + geometry (desc/text may have flipped mic↔send).
        val sameRole =
            liveClickable == target.clickable &&
                liveEditable == target.editable &&
                (liveClassSimple == target.cls || liveViewIdSimple == target.viewId)
        return sameRole &&
            boundsMatch(liveLeft, liveTop, liveRight, liveBottom, target)
    }
}
