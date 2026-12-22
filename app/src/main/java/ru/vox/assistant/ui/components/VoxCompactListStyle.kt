package ru.vox.assistant.ui.components

/**
 * Shared metrics for compact Plan/Memory list rows and the above-pill FAB.
 * Compose reads Int dp constants as `.dp`.
 */
object VoxCompactListStyle {
    const val MIN_TOUCH_DP = 48
    const val ROW_HORIZONTAL_DP = 16
    const val ROW_VERTICAL_DP = 10
    const val SCREEN_HORIZONTAL_DP = 16
    const val SCREEN_TOP_DP = 20
    const val ROW_SPACING_DP = 4

    /** Gap between FAB bottom edge and the content bottom (already clears the pill). */
    const val FAB_ABOVE_PILL_GAP_DP = 16

    const val FAB_END_PADDING_DP = 16
    const val FAB_SIZE_DP = 56

    /** Extra LazyColumn/Column bottom padding so the FAB does not cover last rows. */
    const val LIST_FAB_CLEARANCE_DP =
        FAB_SIZE_DP + FAB_ABOVE_PILL_GAP_DP + 12
}
