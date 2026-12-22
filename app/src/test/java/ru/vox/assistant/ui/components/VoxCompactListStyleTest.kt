package ru.vox.assistant.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoxCompactListStyleTest {

    @Test
    fun touchTargets_meetTalkBackMinimum() {
        assertTrue(VoxCompactListStyle.MIN_TOUCH_DP >= 48)
        assertTrue(VoxCompactListStyle.FAB_SIZE_DP >= 48)
    }

    @Test
    fun fabGap_isWithinTwelveToSixteenDp() {
        assertTrue(
            "FAB above-pill gap must be about 12–16.dp",
            VoxCompactListStyle.FAB_ABOVE_PILL_GAP_DP in 12..16,
        )
        assertEquals(16, VoxCompactListStyle.FAB_END_PADDING_DP)
    }

    @Test
    fun listClearance_coversFabAndGap() {
        assertTrue(
            VoxCompactListStyle.LIST_FAB_CLEARANCE_DP >=
                VoxCompactListStyle.FAB_SIZE_DP + VoxCompactListStyle.FAB_ABOVE_PILL_GAP_DP,
        )
    }
}
