package ru.vox.core.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UserFacingSpeechSanitizerTest {

    @Test
    fun stripsScreenFailureContextForSpeech() {
        val raw =
            "Открыт Telegram — продолжаю через экран. Не удалось нажать Отправить. " +
                "Контекст экрана: pkg=org.telegram.messenger.web; " +
                "узлы=[edit:«Как твоё самочувствие · Сообщение», btn:«Прикрепить медиа», " +
                "text:«Записать голосовое сообщение»]; " +
                "recovery=[back: exhausted_after_3 [fail]]. " +
                "Оцени контекст через read_screen; попробуй navigate_back / open_app. " +
                "Не удалось отправить автоматически. Не сообщай пользователю, что сообщение отправлено."
        val spoken = UserFacingSpeechSanitizer.forSpeech(raw)
        assertFalse(spoken.contains("Контекст экрана"))
        assertFalse(spoken.contains("pkg="))
        assertFalse(spoken.contains("узлы=["))
        assertFalse(spoken.contains("recovery=["))
        assertFalse(spoken.contains("read_screen"))
        assertFalse(spoken.contains("Записать голосовое сообщение"))
        assertTrue(spoken.contains("Не удалось") || spoken.contains("Telegram"))
        assertTrue(spoken.length < raw.length / 2)
    }

    @Test
    fun leavesShortHumanReplyUntouched() {
        val reply = "Сообщение отправлено маме в Telegram."
        assertEquals(reply, UserFacingSpeechSanitizer.forSpeech(reply))
    }

    @Test
    fun detectsScreenDump() {
        assertTrue(
            UserFacingSpeechSanitizer.containsScreenDump(
                "ошибка. Контекст экрана: pkg=x; узлы=[a]; recovery=[b].",
            ),
        )
        assertFalse(UserFacingSpeechSanitizer.containsScreenDump("Краткий ответ пользователю."))
    }
}
