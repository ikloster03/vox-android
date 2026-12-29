package ru.vox.feature.a11y

/**
 * Pure policy for the agent Stop button overlay window.
 * Keeps layout / flag / title rules unit-testable without Android framework I/O.
 */
object ActionStopOverlayPolicy {
    const val WINDOW_TITLE = "VoxActionStop"
    const val TALKBACK_LABEL_RU = "Остановить агента"
    const val TALKBACK_LABEL_EN = "Stop agent"

    /** Minimum touch target edge in dp. */
    const val MIN_TOUCH_DP = 56f

    /** Visual diameter of the round button in dp (may be smaller than touch target). */
    const val BUTTON_SIZE_DP = 56f

    /** Outer margin from screen edges in dp. */
    const val EDGE_MARGIN_DP = 16f

    /** Extra lift above the navigation / gesture inset in dp. */
    const val NAV_GAP_DP = 12f

    /** Fill alpha for the forest-green circle (~65%). */
    const val FILL_ALPHA = 0.65f

    /** Icon alpha on top of the fill. */
    const val ICON_ALPHA = 0.95f

    const val WINDOW_ANIMATIONS = 0
    const val CUTOUT_MODE_ALWAYS = 3
    const val CUTOUT_MODE_SHORT_EDGES = 1

    /** Forest green matching Vox MaterialTheme leaf/primary surface. */
    const val COLOR_FOREST = 0xFF0B1C17.toInt()
    const val COLOR_LEAF = 0xFF3DDC97.toInt()
    const val COLOR_ICON = 0xFFE7F6EF.toInt()

    fun isValidOverlayHostContext(
        isAccessibilityService: Boolean,
        isApplicationContext: Boolean,
    ): Boolean = isAccessibilityService && !isApplicationContext

    /**
     * Touchable stop window: not focusable (IME), not touch-modal (outside passes through),
     * but NOT `FLAG_NOT_TOUCHABLE` so the button receives taps / TalkBack activation.
     */
    fun combineWindowFlags(
        flagNotFocusable: Int,
        flagNotTouchModal: Int,
        flagLayoutInScreen: Int,
    ): Int = flagNotFocusable or flagNotTouchModal or flagLayoutInScreen

    fun isTouchableStopFlags(
        flags: Int,
        flagNotTouchable: Int,
        flagNotTouchModal: Int,
    ): Boolean =
        (flags and flagNotTouchable) == 0 && (flags and flagNotTouchModal) != 0

    fun layoutInDisplayCutoutMode(apiLevel: Int): Int =
        if (apiLevel >= 30) CUTOUT_MODE_ALWAYS else CUTOUT_MODE_SHORT_EDGES

    fun shouldClearFitInsetsTypes(apiLevel: Int): Boolean = apiLevel >= 30

    fun isStopWindowTitle(title: CharSequence?): Boolean =
        title?.toString() == WINDOW_TITLE

    fun isVoxOverlayWindowTitle(title: CharSequence?): Boolean =
        ActionOverlayWindowPolicy.isOverlayWindowTitle(title) || isStopWindowTitle(title)

    fun talkBackLabel(localeIsRu: Boolean): String =
        if (localeIsRu) TALKBACK_LABEL_RU else TALKBACK_LABEL_EN

    /**
     * Layout for a bottom-end floating stop control.
     * Tolerates tiny / zero screen sizes via [ActionOverlayGeometry.safeCoerceIn].
     */
    fun layoutBottomEnd(
        screenW: Float,
        screenH: Float,
        density: Float,
        insetBottom: Float,
        insetEnd: Float = 0f,
    ): StopButtonLayout {
        val d = density.coerceAtLeast(0.5f)
        val size = (BUTTON_SIZE_DP * d).coerceAtLeast(MIN_TOUCH_DP * d)
        val margin = EDGE_MARGIN_DP * d
        val navGap = NAV_GAP_DP * d
        val safeW = screenW.coerceAtLeast(0f)
        val safeH = screenH.coerceAtLeast(0f)
        val bottom = insetBottom.coerceAtLeast(0f) + navGap + margin
        val end = insetEnd.coerceAtLeast(0f) + margin
        val left = ActionOverlayGeometry.safeCoerceIn(
            value = safeW - end - size,
            minimum = 0f,
            maximum = maxOf(0f, safeW - size),
        )
        val top = ActionOverlayGeometry.safeCoerceIn(
            value = safeH - bottom - size,
            minimum = 0f,
            maximum = maxOf(0f, safeH - size),
        )
        return StopButtonLayout(
            left = left,
            top = top,
            size = size,
            marginEnd = end,
            marginBottom = bottom,
        )
    }

    /**
     * Whether the stop chrome should be shown for a highlight session.
     * Coupled 1:1 with highlight session visibility (not paused chrome).
     */
    fun shouldShowStop(highlightSessionVisible: Boolean, suppressed: Boolean): Boolean =
        ActionOverlaySuppressPolicy.effectiveVisible(highlightSessionVisible, suppressed)

    data class StopButtonLayout(
        val left: Float,
        val top: Float,
        val size: Float,
        val marginEnd: Float,
        val marginBottom: Float,
    )
}
