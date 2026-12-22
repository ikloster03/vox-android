package ru.vox.assistant.ui.chat

/**
 * Telegram-style chat list spacing (dp). Pure constants for unit tests.
 */
object ChatLayoutMetrics {
    /** Gap between consecutive bubbles from the same sender. */
    const val IN_GROUP_GAP_DP = 8

    /** Gap before the first bubble of a new sender group. */
    const val BETWEEN_GROUP_GAP_DP = 14

    /** LazyColumn bottom content padding so the last bubble clears the composer. */
    const val LIST_BOTTOM_PADDING_DP = 16

    /** Extra vertical gap between the message list and the composer row. */
    const val COMPOSER_GAP_DP = 12

    /** LazyColumn top content padding. */
    const val LIST_TOP_PADDING_DP = 4

    fun topPaddingForMessage(isFirstInGroup: Boolean): Int =
        if (isFirstInGroup) BETWEEN_GROUP_GAP_DP else IN_GROUP_GAP_DP
}
