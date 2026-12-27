package ru.vox.feature.a11y

import org.junit.Assert.assertEquals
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
        assertFalse(
            TelegramSendClickPolicy.shouldRetrySend(
                composerStillHasText = true,
                attachSheetOpen = true,
                gestureRetriesAlready = 0,
                onChatList = true,
            ),
        )
        assertFalse(
            TelegramSendClickPolicy.shouldRetrySend(
                composerStillHasText = true,
                attachSheetOpen = false,
                gestureRetriesAlready = 0,
                sendAlreadyConfirmed = true,
            ),
        )
    }

    @Test
    fun attachSheetHeuristic_postSendPaperclipIsNotOpenSheet_vox0230() {
        // Live log: after successful Send, empty composer restores «Прикрепить медиа».
        // That lone paperclip MUST NOT set attachOpen (caused Back → chat list → triple send).
        val postSendChatLabels = listOf(
            "Мама",
            "Я тебя люблю",
            "Сообщение",
            "Прикрепить медиа",
            "Эмодзи",
        )
        assertFalse(
            TelegramSendClickPolicy.looksLikeAttachSheetOpen(
                nodeLabels = postSendChatLabels,
                composerVisibleAndEmpty = true,
            ),
        )
        assertFalse(
            TelegramSendClickPolicy.looksLikeAttachSheetOpen(
                nodeLabels = listOf("Прикрепить медиа"),
                composerVisibleAndEmpty = true,
            ),
        )
        assertFalse(
            TelegramSendClickPolicy.looksLikeAttachSheetOpen(
                nodeLabels = listOf("Прикрепить медиа", "Камера"),
                composerVisibleAndEmpty = true,
            ),
        )
    }

    @Test
    fun attachSheetHeuristic_detectsGenuineMultiItemSheet() {
        assertTrue(
            TelegramSendClickPolicy.looksLikeAttachSheetOpen(
                listOf("Галерея", "Файл", "Геопозиция", "Контакт"),
            ),
        )
        assertTrue(
            TelegramSendClickPolicy.looksLikeAttachSheetOpen(
                listOf("Gallery", "File", "Location"),
            ),
        )
        assertEquals(
            setOf("gallery", "file", "location"),
            TelegramSendClickPolicy.distinctAttachSheetCategories(
                listOf("Галерея", "Файл", "Геопозиция"),
            ),
        )
        // Paperclip alone / with unrelated chat chrome is not a sheet.
        assertFalse(
            TelegramSendClickPolicy.looksLikeAttachSheetOpen(
                listOf("Жена ❤️", "Сообщение", "Отправить"),
            ),
        )
    }

    @Test
    fun postSendNormalChat_sendLooksSuccessful_zeroBackZeroRetry_vox0230() {
        val message = "Я тебя люблю"
        val labels = listOf(
            "Мама",
            "в сети",
            message, // sent bubble now in transcript
            "Сообщение", // empty composer placeholder
            "Прикрепить медиа",
        )
        val editableFlags = listOf(false, false, false, true, false)
        assertFalse(
            TelegramSendClickPolicy.looksLikeAttachSheetOpen(
                nodeLabels = labels,
                composerVisibleAndEmpty = true,
            ),
        )
        assertTrue(
            TelegramSendClickPolicy.sendLooksSuccessful(
                editableTexts = listOf("Сообщение"),
                messageText = message,
                nodeLabels = labels,
                editableFlags = editableFlags,
                messageCountBefore = 0,
                messageCountAfter = 1,
                composerVisibleAndEmpty = true,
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
    fun genuineAttachSheet_allowsDismissRetryOnlyWhileComposerStuck() {
        val sheetLabels = listOf("Галерея", "Файл", "Геопозиция", "Опрос")
        assertTrue(TelegramSendClickPolicy.looksLikeAttachSheetOpen(sheetLabels))
        assertTrue(
            TelegramSendClickPolicy.shouldRetrySend(
                composerStillHasText = true,
                attachSheetOpen = true,
                gestureRetriesAlready = 0,
                onChatList = false,
            ),
        )
        assertFalse(
            TelegramSendClickPolicy.sendLooksSuccessful(
                editableTexts = listOf("Я тебя люблю"),
                messageText = "Я тебя люблю",
                nodeLabels = sheetLabels,
                messageCountBefore = 0,
                messageCountAfter = 0,
                composerVisibleAndEmpty = false,
            ),
        )
    }

    @Test
    fun neverClickStaleSendBounds_onChatList() {
        val chatListLabels = listOf(
            "Поиск",
            "Новое сообщение",
            "Опубликовать историю",
            "Чаты",
        )
        assertTrue(TelegramSendClickPolicy.looksLikeChatListScreen(chatListLabels))
        assertFalse(
            TelegramSendClickPolicy.mayClickStaleSendBounds(
                freshMatchFound = false,
                onChatList = true,
                sendAlreadyConfirmed = false,
            ),
        )
        assertFalse(
            TelegramSendClickPolicy.mayClickStaleSendBounds(
                freshMatchFound = false,
                onChatList = false,
                sendAlreadyConfirmed = false,
            ),
        )
        assertTrue(
            TelegramSendClickPolicy.mayClickStaleSendBounds(
                freshMatchFound = true,
                onChatList = false,
                sendAlreadyConfirmed = false,
            ),
        )
        assertFalse(
            TelegramSendClickPolicy.shouldRetrySend(
                composerStillHasText = false,
                attachSheetOpen = true,
                gestureRetriesAlready = 0,
                onChatList = true,
            ),
        )
    }

    @Test
    fun beforeAfterMessageCount_detectsNewOccurrenceWhenTextAlreadyExisted() {
        val message = "Я тебя люблю"
        // Two label slots per bubble (text + desc) in adapter pairing; count API
        // is label-based — simulate two non-editable labels before send.
        val beforeLabels = listOf(message, "Мама", "Сообщение")
        val beforeFlags = listOf(false, false, true)
        val before = TelegramSendClickPolicy.countMessageInChat(
            nodeLabels = beforeLabels,
            messageText = message,
            editableFlags = beforeFlags,
        )
        assertEquals(1, before)

        val afterLabels = listOf(message, message, "Мама", "Сообщение", "Прикрепить медиа")
        val afterFlags = listOf(false, false, false, true, false)
        val after = TelegramSendClickPolicy.countMessageInChat(
            nodeLabels = afterLabels,
            messageText = message,
            editableFlags = afterFlags,
        )
        assertEquals(2, after)
        assertTrue(after > before)
        assertTrue(
            TelegramSendClickPolicy.sendLooksSuccessful(
                editableTexts = listOf("Сообщение"),
                messageText = message,
                nodeLabels = afterLabels,
                editableFlags = afterFlags,
                messageCountBefore = before,
                messageCountAfter = after,
                composerVisibleAndEmpty = true,
            ),
        )
    }

    @Test
    fun failureDetail_emptyComposerAvoidsBlindResendInstruction() {
        val detail = TelegramSendClickPolicy.failureDetail(
            attachSheetOpen = false,
            composerStillHasText = false,
            onChatList = false,
            sendClickSucceeded = true,
            composerCleared = true,
        )
        assertTrue(detail.contains("read_screen"))
        assertTrue(detail.contains("не вызывай send_telegram_message"))
        assertTrue(
            TelegramSendClickPolicy.MSG_DO_NOT_RESEND_BLINDLY.contains("read_screen"),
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
                messageCountBefore = 0,
                messageCountAfter = 0,
                composerVisibleAndEmpty = false,
            ),
        )
        assertTrue(
            TelegramSendClickPolicy.sendLooksSuccessful(
                editableTexts = listOf("Сообщение"),
                messageText = "Я тебя люблю",
                nodeLabels = listOf("Жена ❤️", "Я тебя люблю", "Сообщение"),
                editableFlags = listOf(false, false, true),
                messageCountBefore = 0,
                messageCountAfter = 1,
                composerVisibleAndEmpty = true,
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
