package ru.vox.feature.a11y

/**
 * Pure ranking for accessibility windows so snapshots/clicks target the app
 * under the Vox overlay / HyperOS island instead of [ru.vox.assistant] or a
 * 3-node `miui.systemui.plugin` pill.
 */
object AccessibilityWindowPicker {

    data class Candidate(
        val id: Int,
        val type: Int,
        val layer: Int,
        val packageName: String?,
        /** True when the window root exists and distilled to at least one node. */
        val hasContent: Boolean = true,
        /** Approximate distilled / child node count (higher = richer app UI). */
        val nodeCountHint: Int = if (hasContent) 1 else 0,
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

    /** Windows with this many nodes or fewer are treated as shallow overlays when richer apps exist. */
    const val SHALLOW_NODE_THRESHOLD = 3

    private val SHALLOW_OVERLAY_PACKAGES = setOf(
        "miui.systemui.plugin",
        "com.android.systemui",
    )

    fun isOwnPackage(packageName: String?, ownPackage: String = VoxAccessibilityService.OWN_PACKAGE): Boolean {
        if (packageName.isNullOrBlank()) return false
        return packageName == ownPackage
    }

    /** Title used by [ActionHighlightOverlay] — always excluded from distillation. */
    fun isActionHighlightTitle(title: CharSequence?): Boolean =
        ActionOverlayWindowPolicy.isOverlayWindowTitle(title)

    /** Title used by [ActionStopOverlay] — always excluded from distillation / taps. */
    fun isActionStopTitle(title: CharSequence?): Boolean =
        ActionStopOverlayPolicy.isStopWindowTitle(title)

    /** Any Vox action chrome window (highlight or stop). */
    fun isVoxActionOverlayTitle(title: CharSequence?): Boolean =
        ActionStopOverlayPolicy.isVoxOverlayWindowTitle(title)

    fun isShallowOverlayPackage(packageName: String?): Boolean {
        if (packageName.isNullOrBlank()) return false
        if (packageName in SHALLOW_OVERLAY_PACKAGES) return true
        return packageName.startsWith("miui.systemui")
    }

    /**
     * Thin system / HyperOS island / a11y overlay that must not eclipse a real app window.
     */
    fun isShallowOverlay(candidate: Candidate): Boolean {
        if (candidate.type == TYPE_ACCESSIBILITY_OVERLAY) return true
        if (isShallowOverlayPackage(candidate.packageName)) return true
        if (
            candidate.type == TYPE_SYSTEM &&
            candidate.nodeCountHint in 1..SHALLOW_NODE_THRESHOLD
        ) {
            return true
        }
        return false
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
     * Prefer non-shallow application windows with richer trees, then higher layer.
     * Own-package candidates are always skipped. Shallow overlays are used only when
     * no better window exists.
     */
    fun pickBest(
        candidates: List<Candidate>,
        ownPackage: String = VoxAccessibilityService.OWN_PACKAGE,
    ): Candidate? {
        val usable = candidates.filter { !isOwnPackage(it.packageName, ownPackage) }
        if (usable.isEmpty()) return null

        val withContent = usable.filter { it.hasContent }
        val pool = withContent.ifEmpty { usable }

        val nonShallow = pool.filter { !isShallowOverlay(it) }
        val ranked = nonShallow.ifEmpty { pool }

        return ranked.sortedWith(
            compareByDescending<Candidate> { typePriority(it.type) }
                .thenByDescending { it.nodeCountHint }
                .thenByDescending { it.layer }
                .thenByDescending { it.hasContent },
        ).firstOrNull()
    }
}
