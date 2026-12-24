package ru.vox.feature.a11y

/**
 * Pure policy for verifying Telegram Send after a click and deciding on one
 * gesture-tap retry when the composer still holds the outgoing text or an
 * Attach/media sheet was opened by mistake.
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
     * Heuristic: Attach / media bottom sheet opened (gallery, file, location, …).
     */
    fun looksLikeAttachSheetOpen(nodeLabels: List<String?>): Boolean {
        val hay = nodeLabels.mapNotNull { it?.lowercase()?.trim() }.filter { it.isNotEmpty() }
        if (hay.isEmpty()) return false
        val sheetMarkers = listOf(
            "галерея",
            "gallery",
            "файл",
            "file",
            "местоположение",
            "location",
            "контакт",
            "contact",
            "опрос",
            "poll",
            "музыка",
            "music",
            "камера",
            "camera",
            "прикреп",
            "attach media",
            "attach file",
        )
        var hits = 0
        for (label in hay) {
            if (sheetMarkers.any { label.contains(it) }) hits += 1
        }
        // Need ≥2 distinct sheet-ish labels, or an explicit attach-media title.
        if (hay.any { it.contains("прикреп") || it.contains("attach media") || it.contains("attach file") }) {
            return true
        }
        return hits >= 2
    }

    /**
     * Send is confirmed only when the composer no longer holds the typed text
     * AND an attach sheet is not covering the chat.
     */
    fun sendLooksSuccessful(
        editableTexts: List<String?>,
        messageText: String,
        nodeLabels: List<String?> = emptyList(),
    ): Boolean {
        if (composerStillHasMessage(editableTexts, messageText)) return false
        if (looksLikeAttachSheetOpen(nodeLabels)) return false
        return true
    }

    /**
     * @param gestureRetriesAlready how many direct gesture retries already performed
     *        after the initial semantic click (0 = none yet).
     */
    fun shouldRetrySend(
        composerStillHasText: Boolean,
        attachSheetOpen: Boolean,
        gestureRetriesAlready: Int,
        maxRetries: Int = MAX_GESTURE_RETRIES,
    ): Boolean =
        (composerStillHasText || attachSheetOpen) && gestureRetriesAlready < maxRetries

    @Deprecated(
        message = "Use shouldRetrySend",
        replaceWith = ReplaceWith(
            "shouldRetrySend(composerStillHasText, false, gestureRetriesAlready, maxRetries)",
        ),
    )
    fun shouldRetryGestureTap(
        composerStillHasText: Boolean,
        gestureRetriesAlready: Int,
        maxRetries: Int = MAX_GESTURE_RETRIES,
    ): Boolean = shouldRetrySend(
        composerStillHasText = composerStillHasText,
        attachSheetOpen = false,
        gestureRetriesAlready = gestureRetriesAlready,
        maxRetries = maxRetries,
    )

    const val MSG_TYPED_BUT_NOT_SENT =
        "Текст набран в поле ввода, но не удалось нажать кнопку Отправить"
}
