package ru.vox.assistant.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatLayoutMetricsTest {

    @Test
    fun spacingConstants_matchReadableGaps() {
        assertEquals(8, ChatLayoutMetrics.IN_GROUP_GAP_DP)
        assertEquals(14, ChatLayoutMetrics.BETWEEN_GROUP_GAP_DP)
        assertEquals(16, ChatLayoutMetrics.LIST_BOTTOM_PADDING_DP)
        assertEquals(12, ChatLayoutMetrics.COMPOSER_GAP_DP)
        assertTrue(ChatLayoutMetrics.IN_GROUP_GAP_DP >= 8)
        assertTrue(ChatLayoutMetrics.BETWEEN_GROUP_GAP_DP > ChatLayoutMetrics.IN_GROUP_GAP_DP)
    }

    @Test
    fun topPaddingForMessage_usesGroupRules() {
        assertEquals(
            ChatLayoutMetrics.BETWEEN_GROUP_GAP_DP,
            ChatLayoutMetrics.topPaddingForMessage(isFirstInGroup = true),
        )
        assertEquals(
            ChatLayoutMetrics.IN_GROUP_GAP_DP,
            ChatLayoutMetrics.topPaddingForMessage(isFirstInGroup = false),
        )
    }
}
