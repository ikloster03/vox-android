package ru.vox.feature.a11y

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Goal-state verification with timestamp correlation — Vox follow-up on PR #67.
 */
class TelegramSendGoalTimestampTest {

    private val zone: ZoneId = ZoneId.of("Europe/Moscow")
    private val message = "Я тебя люблю"

    @Test
    fun virtualizedList_beforeEqualsAfter_freshTimestamp_verifiedSent() {
        val taskStarted = ZonedDateTime.of(2026, 12, 28, 18, 29, 10, 0, zone).toInstant()
        val now = ZonedDateTime.of(2026, 12, 28, 18, 29, 45, 0, zone).toInstant()
        // Old identical bubble scrolled away; on-screen match carries current HH:mm.
        val labels = listOf(
            "Мама",
            message,
            "18:29",
            "Сообщение",
            "Прикрепить медиа",
        )
        val flags = listOf(false, false, false, true, false)
        assertTrue(
            TelegramSendClickPolicy.sendLooksSuccessful(
                editableTexts = listOf("Сообщение"),
                messageText = message,
                nodeLabels = labels,
                editableFlags = flags,
                messageCountBefore = 1,
                messageCountAfter = 1,
                composerVisibleAndEmpty = true,
                taskStartedAt = taskStarted,
                now = now,
                zone = zone,
            ),
        )
    }

    @Test
    fun staleTimestamp_twoHoursAgo_notFreshConfirmation() {
        val taskStarted = ZonedDateTime.of(2026, 12, 28, 18, 29, 0, 0, zone).toInstant()
        val now = ZonedDateTime.of(2026, 12, 28, 18, 30, 0, 0, zone).toInstant()
        val labels = listOf(message, "16:22", "Сообщение", "Прикрепить медиа")
        val flags = listOf(false, false, true, false)
        assertFalse(
            TelegramSendClickPolicy.sendLooksSuccessful(
                editableTexts = listOf("Сообщение"),
                messageText = message,
                nodeLabels = labels,
                editableFlags = flags,
                messageCountBefore = 1,
                messageCountAfter = 1,
                composerVisibleAndEmpty = true,
                taskStartedAt = taskStarted,
                now = now,
                zone = zone,
            ),
        )
    }

    @Test
    fun staleTimestamp_yesterday_notFreshConfirmation() {
        val taskStarted = ZonedDateTime.of(2026, 12, 28, 18, 29, 0, 0, zone).toInstant()
        val now = ZonedDateTime.of(2026, 12, 28, 18, 30, 0, 0, zone).toInstant()
        val labels = listOf("Вчера", message, "14:22", "Сообщение")
        val flags = listOf(false, false, false, true)
        // Even with afterCount > beforeCount, a latest match under «Вчера» is
        // not fresh proof of this task's send.
        assertFalse(
            TelegramSendClickPolicy.sendLooksSuccessful(
                editableTexts = listOf("Сообщение"),
                messageText = message,
                nodeLabels = labels,
                editableFlags = flags,
                messageCountBefore = 0,
                messageCountAfter = 1,
                composerVisibleAndEmpty = true,
                taskStartedAt = taskStarted,
                now = now,
                zone = zone,
            ),
        )
        assertFalse(
            TelegramSendClickPolicy.sendLooksSuccessful(
                editableTexts = listOf("Сообщение"),
                messageText = message,
                nodeLabels = labels,
                editableFlags = flags,
                messageCountBefore = 1,
                messageCountAfter = 1,
                composerVisibleAndEmpty = true,
                taskStartedAt = taskStarted,
                now = now,
                zone = zone,
            ),
        )
    }

    @Test
    fun minuteBoundary_task185958_message1830_verified() {
        val taskStarted = ZonedDateTime.of(2026, 12, 28, 18, 29, 58, 0, zone).toInstant()
        val now = ZonedDateTime.of(2026, 12, 28, 18, 30, 8, 0, zone).toInstant()
        val labels = listOf(message, "18:30", "Сообщение")
        val flags = listOf(false, false, true)
        assertTrue(
            TelegramSendClickPolicy.sendLooksSuccessful(
                editableTexts = listOf("Сообщение"),
                messageText = message,
                nodeLabels = labels,
                editableFlags = flags,
                // Count unchanged (virtualized); freshness comes from HH:mm roll-over.
                messageCountBefore = 1,
                messageCountAfter = 1,
                composerVisibleAndEmpty = true,
                taskStartedAt = taskStarted,
                now = now,
                zone = zone,
            ),
        )
    }

    @Test
    fun countUp_withoutTimestampCue_stillVerified() {
        val taskStarted = ZonedDateTime.of(2026, 12, 28, 18, 29, 0, 0, zone).toInstant()
        val now = taskStarted.plusSeconds(2)
        val labels = listOf("Мама", message, "Сообщение")
        val flags = listOf(false, false, true)
        assertTrue(
            TelegramSendClickPolicy.sendLooksSuccessful(
                editableTexts = listOf("Сообщение"),
                messageText = message,
                nodeLabels = labels,
                editableFlags = flags,
                messageCountBefore = 0,
                messageCountAfter = 1,
                composerVisibleAndEmpty = true,
                taskStartedAt = taskStarted,
                now = now,
                zone = zone,
            ),
        )
    }
}
