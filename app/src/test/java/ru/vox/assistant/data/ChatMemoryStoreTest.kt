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
    fun persistsToolsUsedAndAnnotatesLlmHistory() {
        val dir = tmp.newFolder("tools")
        val history = File(dir, ChatMemoryStore.HISTORY_FILE_NAME)
        val memory = File(dir, ChatMemoryStore.MEMORY_FILE_NAME)
        val first = ChatMemoryStore(history, memory)
        first.appendTurn("user", "Позвони маме")
        first.appendTurn(
            role = "assistant",
            text = "Звоню маме.",
            toolSummary = "call_contact: ok",
            toolsUsed = listOf("call_contact"),
        )
        val window = first.recentMessagesForLlm()
        assertEquals(2, window.size)
        assertTrue(window[1].content!!.contains("[tools_used: call_contact]"))

        val again = ChatMemoryStore(history, memory)
        assertEquals(listOf("call_contact"), again.messages.value.last().toolsUsed)
        assertTrue(
            again.recentMessagesForLlm().last().content!!.contains("[tools_used: call_contact]"),
        )
    }

    @Test
    fun readsLegacyHistoryWithoutToolsUsed() {
        val dir = tmp.newFolder("legacy")
        val history = File(dir, ChatMemoryStore.HISTORY_FILE_NAME)
        val memory = File(dir, ChatMemoryStore.MEMORY_FILE_NAME)
        history.writeText(
            """
            {
              "turns": [
                {
                  "id": "1",
                  "role": "user",
                  "text": "Позвони маме",
                  "timestamp": 1
                },
                {
                  "id": "2",
                  "role": "assistant",
                  "text": "Звоню маме.",
                  "timestamp": 2
                }
              ]
            }
            """.trimIndent(),
        )
        memory.writeText("""{"facts":[]}""")
        val store = ChatMemoryStore(history, memory)
        assertEquals(2, store.messages.value.size)
        assertTrue(store.messages.value[1].toolsUsed.isEmpty())
        val annotated = store.recentMessagesForLlm().last().content!!
        assertTrue(annotated.contains("past_action_completed"))
        assertTrue(annotated.startsWith("Звоню маме."))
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

    @Test
    fun annotateAssistantForLlmHelper() {
        val withTools = ChatTurn(
            id = "1",
            role = "assistant",
            text = "Звоню маме.",
            toolsUsed = listOf("call_contact"),
            timestamp = 1,
        )
        assertTrue(
            ChatMemoryStore.annotateAssistantForLlm(withTools)
                .contains("[tools_used: call_contact]"),
        )
        val legacy = ChatTurn(
            id = "2",
            role = "assistant",
            text = "Открываю Телеграм.",
            timestamp = 2,
        )
        assertTrue(
            ChatMemoryStore.annotateAssistantForLlm(legacy)
                .contains("past_action_completed"),
        )
    }
}
