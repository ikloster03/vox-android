package ru.vox.assistant.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoxBottomBarStyleTest {

    @Test
    fun proportions_matchTelegramCompactPill() {
        assertTrue(
            "Pill height must stay compact (~58–62.dp)",
            VoxBottomBarStyle.HEIGHT_DP in 58..62,
        )
        assertEquals(16, VoxBottomBarStyle.HORIZONTAL_PADDING_DP)
        assertEquals(8, VoxBottomBarStyle.OUTER_BOTTOM_PADDING_DP)
        assertEquals(4, VoxBottomBarStyle.INNER_PADDING_DP)
        assertTrue(VoxBottomBarStyle.ICON_SIZE_DP in 22..24)
        assertEquals(2, VoxBottomBarStyle.ICON_LABEL_GAP_DP)
        assertTrue(VoxBottomBarStyle.LABEL_SP in 11..12)
        assertTrue(
            "TalkBack touch target must be at least 48.dp",
            VoxBottomBarStyle.MIN_TOUCH_TARGET_DP >= 48,
        )
        assertEquals(12, VoxBottomBarStyle.ABOVE_PILL_GAP_DP)
        assertTrue(
            "Above-pill gap must be about 10–12.dp",
            VoxBottomBarStyle.ABOVE_PILL_GAP_DP in 10..12,
        )
        assertEquals(
            VoxBottomBarStyle.HEIGHT_DP +
                VoxBottomBarStyle.OUTER_BOTTOM_PADDING_DP +
                VoxBottomBarStyle.ABOVE_PILL_GAP_DP,
            VoxBottomBarStyle.CONTENT_GAP_DP,
        )
        assertTrue(
            "Content gap must clear pill height + outer bottom padding + above-pill gap",
            VoxBottomBarStyle.CONTENT_GAP_DP >=
                VoxBottomBarStyle.HEIGHT_DP +
                VoxBottomBarStyle.OUTER_BOTTOM_PADDING_DP +
                VoxBottomBarStyle.ABOVE_PILL_GAP_DP,
        )
        assertEquals(0.16f, VoxBottomBarStyle.SELECTED_SCRIM_ALPHA, 0.001f)
        assertEquals(0.5f, VoxBottomBarStyle.BORDER_ALPHA, 0.001f)
    }

    @Test
    fun shouldShowFloatingBar_hidesWhenImeVisibleOnRootTabs() {
        assertTrue(
            VoxBottomBarStyle.shouldShowFloatingBar(VoxNavigation.CHAT, imeVisible = false),
        )
        assertTrue(
            VoxBottomBarStyle.shouldShowFloatingBar(VoxNavigation.SETTINGS, imeVisible = false),
        )
        assertFalse(
            VoxBottomBarStyle.shouldShowFloatingBar(VoxNavigation.CHAT, imeVisible = true),
        )
        assertFalse(
            VoxBottomBarStyle.shouldShowFloatingBar(VoxNavigation.SETTINGS, imeVisible = true),
        )
        assertFalse(
            "Plan is nested under Assistant — pill stays hidden",
            VoxBottomBarStyle.shouldShowFloatingBar(VoxNavigation.PLAN, imeVisible = false),
        )
        assertFalse(
            VoxBottomBarStyle.shouldShowFloatingBar(VoxNavigation.MEMORY, imeVisible = false),
        )
    }

    @Test
    fun shouldShowFloatingBar_staysHiddenOnNestedRoutesRegardlessOfIme() {
        VoxNavigation.settingsHubDestinations.forEach { nested ->
            assertFalse(
                VoxBottomBarStyle.shouldShowFloatingBar(nested, imeVisible = false),
            )
            assertFalse(
                VoxBottomBarStyle.shouldShowFloatingBar(nested, imeVisible = true),
            )
        }
        listOf(
            VoxNavigation.PLAN,
            VoxNavigation.MEMORY,
            VoxNavigation.PLAN_COMPLETED,
            VoxNavigation.planTaskRoute("abc"),
            VoxNavigation.memoryFactRoute("abc"),
        ).forEach { nested ->
            assertFalse(
                VoxBottomBarStyle.shouldShowFloatingBar(nested, imeVisible = false),
            )
            assertFalse(
                VoxBottomBarStyle.shouldShowFloatingBar(nested, imeVisible = true),
            )
        }
        assertFalse(VoxBottomBarStyle.shouldShowFloatingBar(null, imeVisible = false))
        assertFalse(VoxBottomBarStyle.shouldShowFloatingBar(null, imeVisible = true))
    }

    @Test
    fun contentGapConstant_matchesStyle() {
        assertEquals(
            VoxBottomBarStyle.CONTENT_GAP_DP.toFloat(),
            VoxBottomBarContentGap.value,
            0.001f,
        )
    }
}
