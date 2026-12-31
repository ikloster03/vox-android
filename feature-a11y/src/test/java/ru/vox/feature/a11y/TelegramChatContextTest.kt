package ru.vox.feature.a11y

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TelegramChatContextTest {

    @Test
    fun alreadyInTargetChatWhenTitleAndMessageFieldPresent() {
        val nodes = listOf(
            node(1, text = "Избранное", viewId = "action_bar_title", editable = false),
            node(2, text = "Сообщение", desc = "Message", cls = "EditText", editable = true),
            node(3, desc = "Отправить", clickable = true),
        )
        val queries = TelegramSendPlanner.chatSearchQueries("Избранное")
        assertTrue(TelegramChatContext.isAlreadyInTargetChat(nodes, queries))
        assertNotNull(TelegramChatContext.findMatchingChatTitle(nodes, queries))
        assertNotNull(TelegramChatContext.findMessageComposer(nodes))
    }

    @Test
    fun savedMessagesAliasMatchesEnglishTitle() {
        val nodes = listOf(
            node(1, text = "Saved Messages", viewId = "action_bar_title", editable = false),
            node(2, desc = "Message", cls = "EditText", editable = true),
        )
        val queries = TelegramSendPlanner.chatSearchQueries("Избранное")
        assertTrue(TelegramChatContext.isAlreadyInTargetChat(nodes, queries))
    }

    @Test
    fun wrongChatIsNotTargetEvenWithComposer() {
        val nodes = listOf(
            node(1, text = "Мама", editable = false),
            node(2, desc = "Message", cls = "EditText", editable = true),
        )
        val queries = TelegramSendPlanner.chatSearchQueries("Избранное")
        assertFalse(TelegramChatContext.isAlreadyInTargetChat(nodes, queries))
        assertNull(TelegramChatContext.findMatchingChatTitle(nodes, queries))
    }

    @Test
    fun titleWithoutComposerIsNotTargetChat() {
        val nodes = listOf(
            node(1, text = "Избранное", editable = false),
            node(2, text = "Вчера", editable = false),
        )
        val queries = TelegramSendPlanner.chatSearchQueries("Избранное")
        assertFalse(TelegramChatContext.isAlreadyInTargetChat(nodes, queries))
    }

    @Test
    fun sparseModalIsNotNavigable() {
        val modal = listOf(
            node(1, text = "Разрешить", clickable = true),
            node(2, text = "Отмена", clickable = true),
            node(3, text = "Доступ к контактам?", editable = false),
            node(4, cls = "Button", clickable = true),
        )
        val queries = TelegramSendPlanner.chatSearchQueries("Избранное")
        assertFalse(TelegramChatContext.isNavigableForChatOpen(modal, queries))
    }

    @Test
    fun searchAffordanceMakesScreenNavigable() {
        val nodes = listOf(
            node(1, desc = "Поиск", clickable = true),
            node(2, text = "Чаты", editable = false),
        )
        val queries = TelegramSendPlanner.chatSearchQueries("Избранное")
        assertTrue(TelegramChatContext.isNavigableForChatOpen(nodes, queries))
        assertNotNull(TelegramChatContext.findSearchAffordance(nodes))
    }

    private fun node(
        id: Int,
        text: String? = null,
        desc: String? = null,
        cls: String? = null,
        viewId: String? = null,
        clickable: Boolean = false,
        editable: Boolean = false,
    ) = ScreenDistiller.DistilledNode(
        id = id,
        text = text,
        desc = desc,
        cls = cls,
        viewId = viewId,
        clickable = clickable,
        editable = editable,
    )
}
