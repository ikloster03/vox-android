package ru.vox.feature.a11y

import kotlin.math.abs

/**
 * Pure rematch rules for locating a [ScreenDistiller.DistilledNode] in a live
 * accessibility tree. Distillation stores [ScreenDistiller.NodeSnapshot.spokenText]
 * in `text`, so rematch MUST compare spoken labels — not raw `AccessibilityNodeInfo.text`.
 *
 * When multiple nodes share the same generic label (alarm toggles), rematch MUST
 * prefer bounds / row context and MUST NOT return the first DFS/`findFirstByText` hit.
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
        return abs(liveLeft - tl) <= tolerancePx &&
            abs(liveTop - tt) <= tolerancePx &&
            abs(liveRight - tr) <= tolerancePx &&
            abs(liveBottom - tb) <= tolerancePx
    }

    fun rowCompatible(
        liveRow: String?,
        targetRow: String?,
    ): Boolean {
        val want = targetRow?.trim().orEmpty()
        if (want.isEmpty()) return true
        val have = liveRow?.trim().orEmpty()
        // Live a11y walk may not know row — rely on bounds in that case.
        if (have.isEmpty()) return true
        return have.contains(want, ignoreCase = true) ||
            want.contains(have, ignoreCase = true) ||
            rowTokensOverlap(have, want)
    }

    /**
     * Prefer exact label+bounds; then closest bounds among label matches; then soft role+bounds.
     * Never return the first duplicate-label peer when the target has usable bounds/row and
     * no unique match can be proven.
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
        liveRow: String? = null,
    ): Boolean {
        if (!rowCompatible(liveRow, target.row)) return false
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
            // Labels alone are insufficient when the target has geometry — require bounds.
            if (targetHasBounds(target)) {
                return boundsMatch(liveLeft, liveTop, liveRight, liveBottom, target)
            }
            return true
        }
        val sameRole =
            liveClickable == target.clickable &&
                liveEditable == target.editable &&
                (liveClassSimple == target.cls || liveViewIdSimple == target.viewId)
        return sameRole &&
            boundsMatch(liveLeft, liveTop, liveRight, liveBottom, target)
    }

    /**
     * Finds the best live distilled node for [target].
     * Prefers label+bounds, then closest label match by center distance, then soft bounds.
     * Returns null when multiple ambiguous label matches cannot be disambiguated.
     */
    fun findBestMatch(
        liveNodes: List<ScreenDistiller.DistilledNode>,
        target: ScreenDistiller.DistilledNode,
    ): ScreenDistiller.DistilledNode? {
        val labelMatches = liveNodes.filter { live ->
            labelsMatch(
                liveSpoken = live.text,
                liveContentDescription = live.desc,
                liveClassSimple = live.cls,
                liveViewIdSimple = live.viewId,
                liveClickable = live.clickable,
                liveEditable = live.editable,
                target = target,
            ) && rowCompatible(live.row, target.row)
        }

        if (labelMatches.size == 1 && !targetHasBounds(target) && target.row.isNullOrBlank()) {
            return labelMatches.single()
        }

        if (targetHasBounds(target)) {
            val exactBounds = labelMatches.firstOrNull { live ->
                val l = live.left ?: return@firstOrNull false
                val t = live.top ?: return@firstOrNull false
                val r = live.right ?: return@firstOrNull false
                val b = live.bottom ?: return@firstOrNull false
                boundsMatch(l, t, r, b, target)
            }
            if (exactBounds != null) return exactBounds

            val closestLabel = closestByCenter(labelMatches, target)
            if (closestLabel != null) return closestLabel
        } else if (labelMatches.size == 1) {
            return labelMatches.single()
        } else if (labelMatches.size > 1) {
            // Ambiguous duplicate labels without usable target geometry.
            return null
        }

        // Soft role + bounds (mic↔Send style drift).
        if (!targetHasBounds(target)) return null
        val soft = liveNodes.filter { live ->
            val l = live.left ?: return@filter false
            val t = live.top ?: return@filter false
            val r = live.right ?: return@filter false
            val b = live.bottom ?: return@filter false
            val sameRole =
                live.clickable == target.clickable &&
                    live.editable == target.editable &&
                    (live.cls == target.cls || live.viewId == target.viewId)
            sameRole &&
                rowCompatible(live.row, target.row) &&
                boundsMatch(l, t, r, b, target)
        }
        return soft.singleOrNull() ?: closestByCenter(soft, target)
    }

    /**
     * Counts live nodes that share the same control label / viewId as [target]
     * (used by ActionMemory ambiguous-click guards).
     */
    fun countLabelMatches(
        liveNodes: List<ScreenDistiller.DistilledNode>,
        target: ScreenDistiller.DistilledNode,
    ): Int {
        val label = (target.text ?: target.desc)?.trim().orEmpty()
        val viewId = target.viewId?.trim().orEmpty()
        return liveNodes.count { live ->
            val liveLabel = (live.text ?: live.desc)?.trim().orEmpty()
            val sameLabel = label.isNotEmpty() && liveLabel.equals(label, ignoreCase = true)
            val sameView = viewId.isNotEmpty() && live.viewId?.equals(viewId, ignoreCase = true) == true
            (sameLabel || sameView) &&
                (live.clickable || live.checked != null || ScreenDistiller.isToggleClass(live.cls))
        }
    }

    fun findByRowContext(
        liveNodes: List<ScreenDistiller.DistilledNode>,
        target: ScreenDistiller.DistilledNode,
        rowContext: String,
    ): ScreenDistiller.DistilledNode? {
        val ctx = rowContext.trim()
        if (ctx.isEmpty()) return null
        val candidates = liveNodes.filter { live ->
            val labelOk = labelsMatch(
                liveSpoken = live.text,
                liveContentDescription = live.desc,
                liveClassSimple = live.cls,
                liveViewIdSimple = live.viewId,
                liveClickable = live.clickable,
                liveEditable = live.editable,
                target = target,
            ) || softLabelCompatible(live, target)
            if (!labelOk) return@filter false
            val row = live.row?.trim().orEmpty()
            row.contains(ctx, ignoreCase = true) ||
                rowTokensOverlap(row, ctx) ||
                (live.text?.contains(ctx, ignoreCase = true) == true) ||
                (live.desc?.contains(ctx, ignoreCase = true) == true)
        }
        return candidates.singleOrNull()
    }

    private fun softLabelCompatible(
        live: ScreenDistiller.DistilledNode,
        target: ScreenDistiller.DistilledNode,
    ): Boolean {
        val targetLabel = (target.text ?: target.desc)?.trim().orEmpty()
        val liveLabel = (live.text ?: live.desc)?.trim().orEmpty()
        if (targetLabel.isNotEmpty() && liveLabel.equals(targetLabel, ignoreCase = true)) {
            return live.clickable || live.checked != null || ScreenDistiller.isToggleClass(live.cls)
        }
        if (!target.viewId.isNullOrBlank() &&
            live.viewId.equals(target.viewId, ignoreCase = true)
        ) {
            return true
        }
        // Target may only store cls/flags for a checkable toggle.
        return target.checked != null &&
            (live.checked != null || ScreenDistiller.isToggleClass(live.cls)) &&
            (target.cls == null || live.cls == target.cls)
    }

    private fun closestByCenter(
        candidates: List<ScreenDistiller.DistilledNode>,
        target: ScreenDistiller.DistilledNode,
    ): ScreenDistiller.DistilledNode? {
        val tl = target.left ?: return null
        val tt = target.top ?: return null
        val tr = target.right ?: return null
        val tb = target.bottom ?: return null
        val tx = (tl + tr) / 2
        val ty = (tt + tb) / 2
        return candidates.minByOrNull { live ->
            val l = live.left ?: return@minByOrNull Long.MAX_VALUE
            val t = live.top ?: return@minByOrNull Long.MAX_VALUE
            val r = live.right ?: return@minByOrNull Long.MAX_VALUE
            val b = live.bottom ?: return@minByOrNull Long.MAX_VALUE
            val dx = ((l + r) / 2 - tx).toLong()
            val dy = ((t + b) / 2 - ty).toLong()
            dx * dx + dy * dy
        }?.takeIf { live ->
            live.left != null && live.top != null && live.right != null && live.bottom != null
        }
    }

    private fun targetHasBounds(target: ScreenDistiller.DistilledNode): Boolean {
        val l = target.left ?: return false
        val t = target.top ?: return false
        val r = target.right ?: return false
        val b = target.bottom ?: return false
        return SemanticClickHelper.isValidTapBounds(l, t, r, b)
    }

    private fun rowTokensOverlap(a: String, b: String): Boolean {
        val ta = tokenize(a)
        val tb = tokenize(b)
        if (ta.isEmpty() || tb.isEmpty()) return false
        return ta.any { it in tb }
    }

    private fun tokenize(value: String): Set<String> =
        value.lowercase()
            .split(Regex("""[^\p{L}\p{N}:]+"""))
            .map { it.trim() }
            .filter { it.length >= 2 }
            .toSet()
}
