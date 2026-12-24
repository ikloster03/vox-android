package ru.vox.feature.a11y

/**
 * Pure policy for [ActionHighlightOverlay] window attach.
 * Keeps OEM/TalkBack rules unit-testable without Android framework I/O.
 */
object ActionOverlayWindowPolicy {
    const val WINDOW_TITLE = "VoxActionHighlight"

    /** System windowAnimations must stay 0 so pause hide is instant. */
    const val WINDOW_ANIMATIONS = 0

    /** LayoutInDisplayCutoutMode: ALWAYS (API 30+). */
    const val CUTOUT_MODE_ALWAYS = 3

    /** LayoutInDisplayCutoutMode: SHORT_EDGES (API 28–29 fallback). */
    const val CUTOUT_MODE_SHORT_EDGES = 1

    /**
     * TYPE_ACCESSIBILITY_OVERLAY must be added through the connected
     * AccessibilityService context — never via applicationContext WindowManager.
     */
    fun isValidOverlayHostContext(
        isAccessibilityService: Boolean,
        isApplicationContext: Boolean,
    ): Boolean = isAccessibilityService && !isApplicationContext

    fun combineWindowFlags(
        flagNotTouchable: Int,
        flagNotFocusable: Int,
        flagNotTouchModal: Int,
        flagLayoutInScreen: Int,
        flagLayoutNoLimits: Int,
    ): Int =
        flagNotTouchable or
            flagNotFocusable or
            flagNotTouchModal or
            flagLayoutInScreen or
            flagLayoutNoLimits

    fun isTalkBackSafeFlags(
        flags: Int,
        flagNotTouchable: Int,
        flagNotFocusable: Int,
    ): Boolean =
        (flags and flagNotTouchable) != 0 && (flags and flagNotFocusable) != 0

    /**
     * Cutout mode for the overlay window.
     * API 30+ uses ALWAYS so the glow hugs the physical edge across bars/cutouts.
     * API 28–29 fall back to SHORT_EDGES.
     */
    fun layoutInDisplayCutoutMode(apiLevel: Int): Int =
        if (apiLevel >= 30) CUTOUT_MODE_ALWAYS else CUTOUT_MODE_SHORT_EDGES

    /** Whether [WindowManager.LayoutParams.fitInsetsTypes] must be cleared to 0. */
    fun shouldClearFitInsetsTypes(apiLevel: Int): Boolean = apiLevel >= 30

    fun describeHostContext(
        className: String,
        isAccessibilityService: Boolean,
        isApplicationContext: Boolean,
    ): String =
        "class=$className a11yService=$isAccessibilityService applicationContext=$isApplicationContext"

    /** True when a window title identifies the Vox action highlight overlay. */
    fun isOverlayWindowTitle(title: CharSequence?): Boolean =
        title?.toString() == WINDOW_TITLE
}
