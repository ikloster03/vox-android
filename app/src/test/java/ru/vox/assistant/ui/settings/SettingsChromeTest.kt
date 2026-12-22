package ru.vox.assistant.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsChromeTest {

    @Test
    fun cardMetrics_matchTelegramStyleContract() {
        assertEquals(20, SettingsChrome.CARD_CORNER_DP)
        assertEquals(16, SettingsChrome.SCREEN_HORIZONTAL_DP)
        assertEquals(12, SettingsChrome.GROUP_SPACING_DP)
        assertTrue(SettingsChrome.BOTTOM_CLEARANCE_DP >= 16)
        assertEquals(72, SettingsChrome.DIVIDER_INSET_DP)
        assertTrue(
            "TalkBack touch target must be at least 48.dp",
            SettingsChrome.MIN_TOUCH_DP >= 48,
        )
    }
}
