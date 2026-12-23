package ru.vox.core.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolCallFormatterTest {

    @Test
    fun formatsSendTelegramWithoutJsonOrFunctionName() {
        val text = ToolCallFormatter.describeForUser(
            BuiltinTools.SEND_TELEGRAM_MESSAGE,
            """{"chat":"Избранное","text":"Привет всем. Как дела?"}""",
        )
        assertTrue(text.contains("Telegram"))
        assertTrue(text.contains("Избранное"))
        assertTrue(text.contains("Привет всем. Как дела?"))
        assertFalse(text.contains("send_telegram_message"))
        assertFalse(text.contains("{"))
        assertFalse(text.contains("}"))
        assertFalse(text.contains("\""))
        assertFalse(text.contains("("))
        assertFalse(text.contains(")"))
    }

    @Test
    fun formatsCallTelegramAndCallContact() {
        assertTrue(
            ToolCallFormatter.describeForUser(
                BuiltinTools.CALL_TELEGRAM,
                """{"name_or_number":"жене"}""",
            ).startsWith("Позвонить в Telegram:"),
        )
        assertTrue(
            ToolCallFormatter.describeForUser(
                BuiltinTools.CALL_CONTACT,
                """{"name_or_number":"мама"}""",
            ).startsWith("Позвонить:"),
        )
    }

    @Test
    fun formatsWeather() {
        assertEquals(
            "Узнать погоду",
            ToolCallFormatter.describeForUser(BuiltinTools.GET_WEATHER, "{}"),
        )
        val withCity = ToolCallFormatter.describeForUser(
            BuiltinTools.GET_WEATHER,
            """{"city":"Москва"}""",
        )
        assertTrue(withCity.contains("Москва"))
        assertFalse(withCity.contains("get_weather"))
    }

    @Test
    fun formatsOpenAppAndCreateNote() {
        assertTrue(
            ToolCallFormatter.describeForUser(
                BuiltinTools.OPEN_APP,
                """{"package":"Заметки"}""",
            ).contains("Открыть приложение"),
        )
        val note = ToolCallFormatter.describeForUser(
            BuiltinTools.CREATE_NOTE,
            """{"title":"Список","body":"молоко и хлеб"}""",
        )
        assertTrue(note.contains("Создать заметку"))
        assertTrue(note.contains("Список"))
        assertTrue(note.contains("молоко и хлеб"))
        assertFalse(note.contains("create_note"))
    }

    @Test
    fun formatsOpenUrl() {
        val text = ToolCallFormatter.describeForUser(
            BuiltinTools.OPEN_URL,
            """{"url":"https://example.com"}""",
        )
        assertTrue(text.contains("Открыть ссылку"))
        assertTrue(text.contains("https://example.com"))
        assertFalse(text.contains("open_url"))
        assertFalse(text.contains("{"))
    }

    @Test
    fun formatsUiActionsAndScrubsUnknownTools() {
        assertEquals(
            "Нажать кнопку",
            ToolCallFormatter.describeForUser(
                BuiltinTools.UI_ACTION,
                """{"action":"click","node":12}""",
            ),
        )
        assertEquals(
            "Нажать Таймер",
            ToolCallFormatter.describeForUser(
                BuiltinTools.UI_ACTION,
                """{"action":"click","node":36,"label":"Таймер"}""",
            ),
        )
        assertTrue(
            ToolCallFormatter.describeForUser(
                BuiltinTools.UI_ACTION,
                """{"action":"set_text","text":"привет"}""",
            ).contains("Ввести текст"),
        )
        val unknown = ToolCallFormatter.describeForUser(
            "weird_tool",
            """{"foo":"bar","x":1}""",
        )
        assertFalse(unknown.contains("{"))
        assertFalse(unknown.contains("\""))
        assertFalse(unknown.contains("("))
    }

    @Test
    fun confirmationPromptIsSpeakableRussian() {
        val prompt = ToolCallFormatter.confirmationPrompt(
            BuiltinTools.SEND_TELEGRAM_MESSAGE,
            """{"chat":"Избранное","text":"Привет"}""",
        )
        assertTrue(prompt.startsWith("Подтвердите действие:"))
        assertTrue(prompt.contains("подтверждаю"))
        assertFalse(prompt.contains("send_telegram_message"))
        assertFalse(prompt.contains("{"))
    }
}
