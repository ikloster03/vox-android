package ru.vox.assistant.ui.navigation

/**
 * Testable layout / visibility policy for the floating bottom pill.
 * Compose reads these Int dp/sp constants as `.dp` / `.sp`.
 */
object VoxBottomBarStyle {
    /** Compact Telegram-like pill body height (icon + label + inner padding). */
    const val HEIGHT_DP = 60

    /** Nearly full-bleed horizontal inset. */
    const val HORIZONTAL_PADDING_DP = 16

    /** Gap above the system navigation gesture/bar. */
    const val OUTER_BOTTOM_PADDING_DP = 8

    /** Inner padding inside the pill around each tab. */
    const val INNER_PADDING_DP = 4

    const val ICON_SIZE_DP = 22
    const val ICON_LABEL_GAP_DP = 2
    const val LABEL_SP = 11
    const val MIN_TOUCH_TARGET_DP = 48

    /**
     * Visual gap between root content (e.g. Chat composer) and the top of the floating pill.
     * System navigation-bar inset is applied separately in [ru.vox.assistant.VoxRoot].
     */
    const val ABOVE_PILL_GAP_DP = 12

    /**
     * Reserved space under root [NavHost] content so the floating pill does not cover UI.
     * Covers pill height + outer bottom padding + [ABOVE_PILL_GAP_DP].
     * Navigation-bar inset is added on top of this when the pill is visible.
     */
    const val CONTENT_GAP_DP = HEIGHT_DP + OUTER_BOTTOM_PADDING_DP + ABOVE_PILL_GAP_DP

    /** Selected tab fill: primary at this alpha over the pill surface. */
    const val SELECTED_SCRIM_ALPHA = 0.16f

    /** Thin border alpha over [androidx.compose.material3.ColorScheme.outlineVariant]. */
    const val BORDER_ALPHA = 0.5f

    /**
     * Floating pill is shown only on root tabs and only while the soft keyboard is closed.
     */
    fun shouldShowFloatingBar(route: String?, imeVisible: Boolean): Boolean =
        VoxNavigation.showsBottomBar(route) && !imeVisible
}
