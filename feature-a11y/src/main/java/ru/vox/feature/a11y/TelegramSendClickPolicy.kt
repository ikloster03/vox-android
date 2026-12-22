package ru.vox.feature.a11y

/**
 * Pure policy for verifying Telegram Send after a click and deciding on one
 * gesture-tap retry when the composer still holds the outgoing text.
 */
object TelegramSendClickPolicy {

    const val POST_CLICK_VERIFY_MS = 400L

    /** Max extra direct gesture taps after the first semantic click. */
    const val MAX_GESTURE_RETRIES = 1

    fun composerStillHasMessage(
        editableTexts: List<String?>,
        messageText: String,
    ): Boolean {
        val needle = messageText.trim()
        if (needle.isEmpty()) return false
        return editableTexts.any { it?.contains(needle) == true }
    }

    /**
     * @param gestureRetriesAlready how many direct gesture retries already performed
     *        after the initial semantic click (0 = none yet).
     */
    fun shouldRetryGestureTap(
        composerStillHasText: Boolean,
        gestureRetriesAlready: Int,
        maxRetries: Int = MAX_GESTURE_RETRIES,
    ): Boolean = composerStillHasText && gestureRetriesAlready < maxRetries
}
