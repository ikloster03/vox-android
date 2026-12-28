package ru.vox.feature.a11y

import ru.vox.core.data.goal.GoalTimestampVerifier
import java.time.Instant
import java.time.ZoneId

/**
 * Pure policy for verifying Telegram Send after a click and deciding on one
 * retry when the composer still holds the outgoing text or a real Attach/media
 * sheet was opened by mistake.
 *
 * Positive goal-state combines occurrence count with timestamp correlation
 * against the task start (`taskStartedAt` / `sendStartedAt`). A lone composer
 * paperclip is never an open attach sheet.
 */
object TelegramSendClickPolicy {

    const val POST_CLICK_VERIFY_MS = 400L

    /** Max extra Send attempts after the first semantic click. */
    const val MAX_GESTURE_RETRIES = 1

    /** Max label length considered for sheet-item matching (skip long chat bubbles). */
    private const val SHEET_LABEL_MAX_LEN = 40

    /** Prefix length used when counting long outgoing messages in the transcript. */
    const val MESSAGE_MATCH_PREFIX_LEN = 48

    fun composerStillHasMessage(
        editableTexts: List<String?>,
        messageText: String,
    ): Boolean {
        val needle = messageText.trim()
        if (needle.isEmpty()) return false
        return editableTexts.any { it?.contains(needle) == true }
    }

    /**
     * Count how many non-editable chat labels contain the outgoing message
     * (full text, or a stable prefix for long bodies). Editable composers are
     * excluded so the typed draft is not counted as a sent bubble.
     */
    fun countMessageInChat(
        nodeLabels: List<String?>,
        messageText: String,
        editableFlags: List<Boolean> = emptyList(),
    ): Int {
        val needle = normalizeMessageNeedle(messageText) ?: return 0
        var count = 0
        for (index in nodeLabels.indices) {
            if (editableFlags.getOrNull(index) == true) continue
            val label = normalizeLabel(nodeLabels[index]) ?: continue
            if (labelContainsMessage(label, needle)) count += 1
        }
        return count
    }

    fun messageVisibleInChat(
        nodeLabels: List<String?>,
        messageText: String,
        editableFlags: List<Boolean> = emptyList(),
    ): Boolean = countMessageInChat(nodeLabels, messageText, editableFlags) > 0

    /**
     * True when the distilled tree looks like the Telegram main chat list
     * (search + new-message / story affordances) rather than an open chat.
     */
    fun looksLikeChatListScreen(nodeLabels: List<String?>): Boolean {
        val hay = nodeLabels.mapNotNull { normalizeLabel(it) }
        if (hay.isEmpty()) return false
        val hasSearch = hay.any { it == "поиск" || it.contains("поиск") || it == "search" || it.startsWith("search ") }
        val hasNewMessage = hay.any {
            it.contains("новое сообщение") || it.contains("new message")
        }
        val hasStory = hay.any {
            it.contains("опубликовать историю") || it.contains("new story")
        }
        // Chat list: search chrome plus at least one main-list FAB/action.
        return hasSearch && (hasNewMessage || hasStory)
    }

    /**
     * Heuristic: Attach / media bottom sheet opened (gallery, file, location, …).
     *
     * A lone composer paperclip («Прикрепить медиа» / «Attach») is NOT an open
     * sheet — that icon is always present on an empty Telegram composer.
     */
    fun looksLikeAttachSheetOpen(
        nodeLabels: List<String?>,
        composerVisibleAndEmpty: Boolean = false,
    ): Boolean {
        val categories = distinctAttachSheetCategories(nodeLabels)
        if (categories.size >= 2) return true
        // Never treat a visible empty composer + paperclip as an open sheet.
        if (composerVisibleAndEmpty) return false
        return false
    }

    /**
     * Distinct sheet-only categories present in short labels (excludes paperclip).
     */
    fun distinctAttachSheetCategories(nodeLabels: List<String?>): Set<String> {
        val found = linkedSetOf<String>()
        for (raw in nodeLabels) {
            val label = normalizeLabel(raw) ?: continue
            if (label.length > SHEET_LABEL_MAX_LEN) continue
            if (isComposerPaperclipLabel(label)) continue
            categoryForSheetLabel(label)?.let { found += it }
        }
        return found
    }

    fun isComposerPaperclipLabel(label: String): Boolean {
        val h = label.lowercase().trim()
        if (h.isBlank()) return false
        // Paperclip / attach affordance on the composer row — not a sheet item.
        if (h == "прикрепить" || h == "attach") return true
        if (h.contains("прикрепить медиа") || h.contains("attach media")) return true
        if (h.contains("прикрепить файл") || h.contains("attach file")) return true
        if (h.startsWith("прикреп") && !h.contains("галере") && !h.contains("файл")) {
            // Short paperclip-ish labels without sheet item wording.
            return h.length <= 28
        }
        return false
    }

    /**
     * Send is confirmed when the composer no longer holds the typed text AND
     * goal evidence is fresh relative to [taskStartedAt]:
     * - `afterCount > beforeCount` with empty composer (timestamp OK or unknown), or
     * - latest matching bubble's time cue falls in the task window (covers
     *   virtualized lists where an older duplicate scrolled off-screen), or
     * - OEM settle: empty composer, no visible match, not on chat list.
     *
     * A matching bubble whose only time cue is **stale** (yesterday / earlier
     * hour) MUST NOT count as fresh proof of sending.
     */
    fun sendLooksSuccessful(
        editableTexts: List<String?>,
        messageText: String,
        nodeLabels: List<String?> = emptyList(),
        editableFlags: List<Boolean> = emptyList(),
        messageCountBefore: Int = 0,
        messageCountAfter: Int? = null,
        composerVisibleAndEmpty: Boolean = false,
        taskStartedAt: Instant? = null,
        now: Instant = Instant.now(),
        zone: ZoneId = ZoneId.systemDefault(),
        timeCorrelation: GoalTimestampVerifier.CorrelationResult? = null,
    ): Boolean {
        if (composerStillHasMessage(editableTexts, messageText)) return false
        if (looksLikeAttachSheetOpen(nodeLabels, composerVisibleAndEmpty)) return false
        if (looksLikeChatListScreen(nodeLabels)) return false

        val after = messageCountAfter
            ?: countMessageInChat(nodeLabels, messageText, editableFlags)
        val correlation = timeCorrelation
            ?: taskStartedAt?.let {
                GoalTimestampVerifier.correlateLatestMatchingMessage(
                    nodeLabels = nodeLabels,
                    messageText = messageText,
                    taskStartedAt = it,
                    editableFlags = editableFlags,
                    now = now,
                    zone = zone,
                )
            }

        val timeOk = correlation?.matchesTaskWindow == true
        val timeParsed = correlation?.latestParsed != null
        val timeStale = timeParsed && !timeOk
        val countUp = after > messageCountBefore

        if (!composerVisibleAndEmpty) {
            // Without a cleared composer we never claim success.
            return false
        }

        // A positively stale latest-match cue is never fresh proof — even when
        // afterCount rose (old bubble scrolled in / date header «Вчера»).
        if (timeStale) {
            return false
        }

        // New occurrence after click with fresh or unknown time cue.
        if (countUp) {
            return true
        }

        // Virtualized list: count unchanged, but latest match is inside the
        // task window (e.g. HH:mm matches sendStartedAt).
        if (timeOk && after > 0) {
            return true
        }

        // OEM settle fallback: empty composer, no matching bubble on screen.
        return after == 0
    }

    fun correlateSendTimestamp(
        nodeLabels: List<String?>,
        messageText: String,
        taskStartedAt: Instant,
        editableFlags: List<Boolean> = emptyList(),
        now: Instant = Instant.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): GoalTimestampVerifier.CorrelationResult =
        GoalTimestampVerifier.correlateLatestMatchingMessage(
            nodeLabels = nodeLabels,
            messageText = messageText,
            taskStartedAt = taskStartedAt,
            editableFlags = editableFlags,
            now = now,
            zone = zone,
        )

    /**
     * Decide whether a Send retry is allowed.
     *
     * Never retry on the chat list, never retry with only a false attach flag
     * when the composer is already empty (message likely already sent).
     */
    fun shouldRetrySend(
        composerStillHasText: Boolean,
        attachSheetOpen: Boolean,
        gestureRetriesAlready: Int,
        maxRetries: Int = MAX_GESTURE_RETRIES,
        onChatList: Boolean = false,
        sendAlreadyConfirmed: Boolean = false,
    ): Boolean {
        if (sendAlreadyConfirmed) return false
        if (onChatList) return false
        if (gestureRetriesAlready >= maxRetries) return false
        // Empty composer + no stuck text: do not "retry" just because of a
        // (possibly false) attach flag — Back would leave the chat.
        if (!composerStillHasText && !attachSheetOpen) return false
        if (!composerStillHasText && attachSheetOpen) {
            // Real sheet with cleared composer is unusual; still allow one
            // dismiss+recheck path, but caller must not use stale Send bounds.
            return true
        }
        return composerStillHasText || attachSheetOpen
    }

    /**
     * Whether a stale distilled Send match may be clicked after a rematch miss.
     */
    fun mayClickStaleSendBounds(
        freshMatchFound: Boolean,
        onChatList: Boolean,
        sendAlreadyConfirmed: Boolean,
    ): Boolean {
        if (sendAlreadyConfirmed) return false
        if (onChatList) return false
        return freshMatchFound
    }

    /**
     * Honest failure copy: when Send likely already went through, tell the model
     * to inspect via read_screen instead of blindly calling send again.
     */
    fun failureDetail(
        attachSheetOpen: Boolean,
        composerStillHasText: Boolean,
        onChatList: Boolean,
        sendClickSucceeded: Boolean,
        composerCleared: Boolean,
    ): String = when {
        onChatList && sendClickSucceeded && composerCleared ->
            "отправка, возможно, уже прошла, но экран ушёл из чата — проверь через read_screen, " +
                "не вызывай send_telegram_message повторно без проверки"
        attachSheetOpen -> "открылось меню прикрепления файлов вместо Отправить"
        composerStillHasText -> "текст остался в поле ввода"
        sendClickSucceeded && composerCleared ->
            "отправка не подтверждена в ленте чата — проверь через read_screen, " +
                "не вызывай send_telegram_message повторно без проверки"
        else -> "отправка не подтверждена"
    }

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

    const val MSG_DO_NOT_RESEND_BLINDLY =
        "Не вызывай send_telegram_message повторно без проверки экрана через read_screen."

    private fun normalizeMessageNeedle(messageText: String): String? {
        val trimmed = messageText.trim()
        if (trimmed.isEmpty()) return null
        return if (trimmed.length <= MESSAGE_MATCH_PREFIX_LEN) {
            trimmed.lowercase()
        } else {
            trimmed.take(MESSAGE_MATCH_PREFIX_LEN).lowercase()
        }
    }

    private fun normalizeLabel(raw: String?): String? {
        val value = raw?.trim()?.lowercase()?.replace('ё', 'е') ?: return null
        return value.takeIf { it.isNotEmpty() }
    }

    private fun labelContainsMessage(label: String, needle: String): Boolean =
        label.contains(needle)

    private fun categoryForSheetLabel(label: String): String? {
        val h = label
        return when {
            h.contains("галере") || h.contains("gallery") -> "gallery"
            h == "файл" || h.startsWith("файл ") || h == "file" || h.startsWith("file ") ||
                h.contains("файл") && h.length <= 16 ||
                h.contains("file") && h.length <= 16 -> "file"
            h.contains("геопозиц") || h.contains("местополож") || h.contains("location") -> "location"
            h.contains("контакт") || h.contains("contact") -> "contact"
            h.contains("опрос") || h.contains("poll") -> "poll"
            // Prefer short music sheet items; skip "музыка в профиле …".
            (h == "музыка" || h.startsWith("музыка ") || h == "music" || h.startsWith("music ")) &&
                h.length <= 24 -> "music"
            h.contains("камер") || h.contains("camera") -> "camera"
            else -> null
        }
    }
}
