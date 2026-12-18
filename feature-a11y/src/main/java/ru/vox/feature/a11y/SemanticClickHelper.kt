package ru.vox.feature.a11y

/**
 * Pure helpers for semantic click + coordinate-tap fallback.
 * Android node traversal stays in [VoxAccessibilityService]; this object is unit-tested.
 */
object SemanticClickHelper {

    /** Max ancestors to walk when ACTION_CLICK fails / node is not clickable. */
    const val MAX_PARENT_WALK = 6

    /** Short tap duration for [android.accessibilityservice.GestureDescription]. */
    const val TAP_DURATION_MS = 55L

    /**
     * Classes that are almost always too broad to click as a "parent row" fallback
     * (would activate the whole list / scroll container).
     */
    private val TOO_BROAD_SIMPLE_NAMES = setOf(
        "RecyclerView",
        "ListView",
        "ScrollView",
        "HorizontalScrollView",
        "NestedScrollView",
        "ViewPager",
        "ViewPager2",
        "AbsListView",
        "GridView",
    )

    fun isValidTapBounds(left: Int, top: Int, right: Int, bottom: Int): Boolean =
        right > left && bottom > top && (right - left) >= 2 && (bottom - top) >= 2

    fun tapCenterX(left: Int, right: Int): Float = (left + right) / 2f

    fun tapCenterY(top: Int, bottom: Int): Float = (top + bottom) / 2f

    fun isTooBroadClickTarget(className: String?): Boolean {
        if (className.isNullOrBlank()) return false
        val simple = className.substringAfterLast('.')
        return simple in TOO_BROAD_SIMPLE_NAMES
    }

    /**
     * Whether to keep walking parents after a failed (or non-clickable) click attempt.
     */
    fun shouldContinueParentWalk(
        depth: Int,
        parentClassName: String?,
        maxDepth: Int = MAX_PARENT_WALK,
    ): Boolean {
        if (depth >= maxDepth) return false
        if (isTooBroadClickTarget(parentClassName)) return false
        return true
    }
}
