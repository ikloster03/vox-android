package ru.vox.feature.a11y

/**
 * Pure policy for [ActionHighlightOverlay] window attach.
 * Keeps OEM/TalkBack rules unit-testable without Android framework I/O.
 */
object ActionOverlayWindowPolicy {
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

    fun describeHostContext(
        className: String,
        isAccessibilityService: Boolean,
        isApplicationContext: Boolean,
    ): String =
        "class=$className a11yService=$isAccessibilityService applicationContext=$isApplicationContext"
}
