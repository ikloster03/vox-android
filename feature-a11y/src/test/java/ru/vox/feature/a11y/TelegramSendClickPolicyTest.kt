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
    fun shouldRetryGestureTap_onceWhenTextRemains() {
        assertTrue(
            TelegramSendClickPolicy.shouldRetryGestureTap(
                composerStillHasText = true,
                gestureRetriesAlready = 0,
            ),
        )
        assertFalse(
            TelegramSendClickPolicy.shouldRetryGestureTap(
                composerStillHasText = true,
                gestureRetriesAlready = 1,
            ),
        )
        assertFalse(
            TelegramSendClickPolicy.shouldRetryGestureTap(
                composerStillHasText = false,
                gestureRetriesAlready = 0,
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
