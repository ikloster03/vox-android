package ru.vox.feature.a11y

/**
 * Pure ranking for accessibility windows so snapshots/clicks target the app
 * under the Vox overlay instead of [ru.vox.assistant] itself.
 */
object AccessibilityWindowPicker {

    data class Candidate(
        val id: Int,
        val type: Int,
        val layer: Int,
        val packageName: String?,
        /** True when the window root exists and distilled to at least one node. */
        val hasContent: Boolean = true,
    )

    /**
     * Android [android.view.accessibility.AccessibilityWindowInfo] type constants
     * mirrored for JVM unit tests without framework deps.
     */
    const val TYPE_APPLICATION = 1
    const val TYPE_INPUT_METHOD = 2
    const val TYPE_SYSTEM = 3
    const val TYPE_ACCESSIBILITY_OVERLAY = 4
    const val TYPE_SPLIT_SCREEN_DIVIDER = 5

    fun isOwnPackage(packageName: String?, ownPackage: String = VoxAccessibilityService.OWN_PACKAGE): Boolean {
        if (packageName.isNullOrBlank()) return false
        return packageName == ownPackage
    }

    fun typePriority(type: Int): Int = when (type) {
        TYPE_APPLICATION -> 4
        TYPE_SPLIT_SCREEN_DIVIDER -> 3
        TYPE_SYSTEM -> 1
        TYPE_ACCESSIBILITY_OVERLAY -> 0
        TYPE_INPUT_METHOD -> 0
        else -> 2
    }

    /**
     * Prefer higher [Candidate.layer] (topmost first among equals), then richer
     * type priority, then windows that actually have distilled content.
     * Own-package candidates are always skipped.
     */
    fun pickBest(
        candidates: List<Candidate>,
        ownPackage: String = VoxAccessibilityService.OWN_PACKAGE,
    ): Candidate? {
        val usable = candidates.filter { !isOwnPackage(it.packageName, ownPackage) }
        if (usable.isEmpty()) return null

        val withContent = usable.filter { it.hasContent }
        val pool = withContent.ifEmpty { usable }

        return pool.sortedWith(
            compareByDescending<Candidate> { typePriority(it.type) }
                .thenByDescending { it.layer }
                .thenByDescending { it.hasContent },
        ).firstOrNull()
    }
}
