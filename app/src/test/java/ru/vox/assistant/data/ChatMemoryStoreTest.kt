package ru.vox.assistant.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ChatMemoryStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun store(): ChatMemoryStore {
        val dir = tmp.newFolder("vox")
        return ChatMemoryStore(
            historyFile = File(dir, ChatMemoryStore.HISTORY_FILE_NAME),
            memoryFile = File(dir, ChatMemoryStore.MEMORY_FILE_NAME),
        )
    }

    @Test
    fun persistsTurnsAcrossReload() {
        val dir = tmp.newFolder("persist")
        val history = File(dir, ChatMemoryStore.HISTORY_FILE_NAME)
        val memory = File(dir, ChatMemoryStore.MEMORY_FILE_NAME)
        val first = ChatMemoryStore(history, memory)
        first.appendTurn("user", "привет")
        first.appendTurn("assistant", "здравствуйте")

        val second = ChatMemoryStore(history, memory)
        assertEquals(2, second.messages.value.size)
        assertEquals("привет", second.messages.value[0].text)
        assertEquals("здравствуйте", second.messages.value[1].text)
    }

    @Test
    fun contextWindowSlicesLastN() {
        val s = store()
        repeat(25) { i ->
            s.appendTurn("user", "u$i")
            s.appendTurn("assistant", "a$i")
        }
        val window = s.recentMessagesForLlm(limit = 20)
        assertEquals(20, window.size)
        assertEquals("u15", window.first().content)
        assertEquals("a24", window.last().content)
    }

    @Test
    fun memoryAddAndDelete() {
        val s = store()
        val fact = s.addFact("моя жена Надя")
        assertEquals(1, s.facts.value.size)
        assertTrue(s.formatMemoryForPrompt().contains("Надя"))
        assertTrue(s.deleteFactById(fact.id))
        assertTrue(s.facts.value.isEmpty())
    }

    @Test
    fun forgetByTextFragment() {
        val s = store()
        s.addFact("любимый цвет синий")
        assertTrue(s.forgetFact("синий"))
        assertFalse(s.forgetFact("синий"))
    }

    @Test
    fun clearChatKeepsMemory() {
        val s = store()
        s.appendTurn("user", "раз")
        s.addFact("факт")
        s.clearChat()
        assertTrue(s.messages.value.isEmpty())
        assertEquals(1, s.facts.value.size)
    }
}
