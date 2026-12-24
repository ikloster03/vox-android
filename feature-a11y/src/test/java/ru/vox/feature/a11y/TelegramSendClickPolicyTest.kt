package ru.vox.feature.a11y

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TelegramSendClickPolicyTest {

    @Test
    fun composerStillHasMessage_detectsNeedle() {
        assertTrue(
            TelegramSendClickPolicy.composerStillHasMessage(
                editableTexts = listOf("Как твоё самочувствие", "Поиск"),
                messageText = "Как твоё самочувствие",
            ),
        )
        assertFalse(
            TelegramSendClickPolicy.composerStillHasMessage(
                editableTexts = listOf("Сообщение", null),
                messageText = "Как твоё самочувствие",
            ),
        )
    }

    @Test
    fun shouldRetrySend_onceWhenTextRemainsOrAttachOpened() {
        assertTrue(
            TelegramSendClickPolicy.shouldRetrySend(
                composerStillHasText = true,
                attachSheetOpen = false,
                gestureRetriesAlready = 0,
            ),
        )
        assertTrue(
            TelegramSendClickPolicy.shouldRetrySend(
                composerStillHasText = false,
                attachSheetOpen = true,
                gestureRetriesAlready = 0,
            ),
        )
        assertFalse(
            TelegramSendClickPolicy.shouldRetrySend(
                composerStillHasText = true,
                attachSheetOpen = true,
                gestureRetriesAlready = 1,
            ),
        )
        assertFalse(
            TelegramSendClickPolicy.shouldRetrySend(
                composerStillHasText = false,
                attachSheetOpen = false,
                gestureRetriesAlready = 0,
            ),
        )
    }

    @Test
    fun attachSheetHeuristic_detectsMediaMenu() {
        assertTrue(
            TelegramSendClickPolicy.looksLikeAttachSheetOpen(
                listOf("Галерея", "Файл", "Местоположение", "Контакт"),
            ),
        )
        assertTrue(
            TelegramSendClickPolicy.looksLikeAttachSheetOpen(
                listOf("Прикрепить медиа", "Камера"),
            ),
        )
        assertFalse(
            TelegramSendClickPolicy.looksLikeAttachSheetOpen(
                listOf("Жена ❤️", "Сообщение", "Отправить"),
            ),
        )
    }

    @Test
    fun sendLooksSuccessful_failsWhenTextRemainsOrAttachOpen() {
        assertFalse(
            TelegramSendClickPolicy.sendLooksSuccessful(
                editableTexts = listOf("Я тебя люблю"),
                messageText = "Я тебя люблю",
            ),
        )
        assertFalse(
            TelegramSendClickPolicy.sendLooksSuccessful(
                editableTexts = listOf("Сообщение"),
                messageText = "Я тебя люблю",
                nodeLabels = listOf("Галерея", "Файл", "Местоположение"),
            ),
        )
        assertTrue(
            TelegramSendClickPolicy.sendLooksSuccessful(
                editableTexts = listOf("Сообщение"),
                messageText = "Я тебя люблю",
                nodeLabels = listOf("Жена ❤️", "Отправить"),
            ),
        )
    }

    @Test
    fun sendMatch_exposesValidBoundsForGestureRetry() {
        val match = TelegramSendButtonFinder.Match(
            nodeId = 12,
            method = TelegramSendButtonFinder.MatchMethod.BOUNDS,
            left = 900,
            top = 2200,
            right = 1080,
            bottom = 2350,
        )
        assertTrue(match.hasBounds)
        assertFalse(
            TelegramSendButtonFinder.Match(
                nodeId = 1,
                method = TelegramSendButtonFinder.MatchMethod.DESC,
            ).hasBounds,
        )
    }
}
