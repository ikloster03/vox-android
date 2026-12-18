package ru.vox.feature.a11y

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TelegramSendPlannerTest {

    @Test
    fun searchAlwaysUsesChatNeverMessageBody() {
        val chat = "Избранное"
        val text = "Привет всем. Как дела?"
        assertEquals(chat, TelegramSendPlanner.searchQuery(chat, text))
        assertEquals(text, TelegramSendPlanner.messageBody(chat, text))
        assertTrue(
            TelegramSendPlanner.expectedSteps.indexOf(TelegramSendPlanner.Step.TYPE_CHAT_IN_SEARCH) <
                TelegramSendPlanner.expectedSteps.indexOf(TelegramSendPlanner.Step.TYPE_MESSAGE_BODY),
        )
    }

    @Test
    fun swapsWhenModelPutsMessageIntoChatArg() {
        val normalized = TelegramSendPlanner.normalizeChatAndText(
            chat = "Привет всем. Как дела?",
            text = "Избранное",
        )
        assertTrue(normalized.swapped)
        assertEquals("Избранное", normalized.chat)
        assertEquals("Привет всем. Как дела?", normalized.text)
        assertEquals(
            "Избранное",
            TelegramSendPlanner.searchQuery("Привет всем. Как дела?", "Избранное"),
        )
    }

    @Test
    fun expandsSavedMessagesAliases() {
        val queries = TelegramSendPlanner.chatSearchQueries("Избранное")
        assertTrue(queries.any { it.contains("Saved", ignoreCase = true) })
        assertTrue(queries.any { it.contains("Избранное", ignoreCase = true) })
    }

    @Test
    fun distinguishesSearchAndMessageFields() {
        assertTrue(TelegramSendPlanner.looksLikeSearchField("Поиск"))
        assertTrue(TelegramSendPlanner.looksLikeSearchField("Search"))
        assertFalse(TelegramSendPlanner.looksLikeMessageField("Поиск"))
        assertTrue(TelegramSendPlanner.looksLikeMessageField("Сообщение"))
        assertTrue(TelegramSendPlanner.looksLikeMessageField("Message"))
        assertFalse(TelegramSendPlanner.looksLikeSearchField("Сообщение"))
    }
}
