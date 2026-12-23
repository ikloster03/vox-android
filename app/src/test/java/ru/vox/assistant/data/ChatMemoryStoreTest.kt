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
    fun persistsToolsUsedButDoesNotInjectTagsIntoLlmHistory() {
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
        assertEquals("Звоню маме.", window[1].content)
        assertFalse(window[1].content!!.contains("[tools_used:"))
        assertFalse(window[1].content!!.contains("past_action_completed"))

        val again = ChatMemoryStore(history, memory)
        assertEquals(listOf("call_contact"), again.messages.value.last().toolsUsed)
        assertEquals("Звоню маме.", again.recentMessagesForLlm().last().content)
    }

    @Test
    fun stripsLegacyToolsUsedTagsFromHistoryAndLlmWindow() {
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
                  "text": "Звоню маме.\n[tools_used: call_contact]",
                  "timestamp": 2
                },
                {
                  "id": "3",
                  "role": "assistant",
                  "text": "Открываю Телеграм.\n[past_action_completed — при повторе команды вызови инструмент заново]",
                  "timestamp": 3
                }
              ]
            }
            """.trimIndent(),
        )
        memory.writeText("""{"facts":[]}""")
        val store = ChatMemoryStore(history, memory)
        assertEquals(3, store.messages.value.size)
        assertEquals("Звоню маме.", store.messages.value[1].text)
        assertEquals("Открываю Телеграм.", store.messages.value[2].text)

        val llm = store.recentMessagesForLlm()
        assertTrue(llm.none { it.content!!.contains("[tools_used:") })
        assertTrue(llm.none { it.content!!.contains("past_action_completed") })
        assertEquals("Звоню маме.", llm[1].content)
    }

    @Test
    fun appendTurnStripsHallucinatedMetaTags() {
        val s = store()
        s.appendTurn(
            "assistant",
            "Заметки открыты. [tools_used: open_app]",
        )
        assertEquals("Заметки открыты.", s.messages.value.last().text)
        assertEquals("Заметки открыты.", s.recentMessagesForLlm().last().content)
    }

    @Test
    fun appendTurnAndLlmContextSanitizeRawClickCommands() {
        val s = store()
        s.appendTurn("user", "Поставь будильник на 16:30")
        s.appendTurn(
            "assistant",
            "Открыто: Часы\nclick 27\nclick 27\nclick 27.",
        )
        val stored = s.messages.value.last().text
        assertFalse(stored.contains("click 27"))
        assertFalse(stored.contains("click"))
        val llm = s.recentMessagesForLlm().last().content!!
        assertFalse(llm.contains("click 27"))
        assertFalse(llm.contains("click"))
    }

    @Test
    fun appendTurnSanitizesErrorNodeRequiredStepGlue() {
        val s = store()
        s.appendTurn("user", "Отмени будильник на 16:30")
        s.appendTurn(
            "assistant",
            "Открыто: Часы error: node required Прокручиваю экран Нажимаю Включено Нажимаю Отключен насовсем",
        )
        val stored = s.messages.value.last().text
        assertFalse(stored.contains("error: node required"))
        assertFalse(stored.contains("Прокручиваю экран"))
        assertFalse(stored.contains("Нажимаю Включено"))
        assertTrue(stored.contains("Часы") || stored.contains("шаги") || stored.contains("устройстве"))
    }

    @Test
    fun loadsPoisonedHistorySanitizedForLlmWithoutClearingChat() {
        val dir = tmp.newFolder("poison")
        val history = File(dir, ChatMemoryStore.HISTORY_FILE_NAME)
        val memory = File(dir, ChatMemoryStore.MEMORY_FILE_NAME)
        history.writeText(
            """
            {
              "turns": [
                {
                  "id": "1",
                  "role": "user",
                  "text": "Поставь будильник на 16:30",
                  "timestamp": 1
                },
                {
                  "id": "2",
                  "role": "assistant",
                  "text": "Открыто: Часы\nclick 27\nclick 27.",
                  "timestamp": 2
                }
              ]
            }
            """.trimIndent(),
        )
        memory.writeText("""{"facts":[]}""")
        val store = ChatMemoryStore(history, memory)
        assertEquals(2, store.messages.value.size)
        assertFalse(store.messages.value[1].text.contains("click"))
        val llm = store.recentMessagesForLlm()
        assertFalse(llm.last().content!!.contains("click"))
        // File rewritten without raw commands.
        assertFalse(history.readText().contains("click 27"))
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
    fun memoryEditFact_updatesSameId() {
        val s = store()
        val fact = s.addFact("старый факт")
        val updated = s.editFact(fact.id, "новый факт")
        assertEquals(fact.id, updated!!.id)
        assertEquals("новый факт", updated.text)
        assertEquals(1, s.facts.value.size)
        assertEquals("новый факт", s.facts.value.single().text)
        assertEquals(null, s.editFact("missing", "x"))
        assertEquals(null, s.editFact(fact.id, "   "))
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
    fun contentForLlmNeverAnnotatesTools() {
        val withTools = ChatTurn(
            id = "1",
            role = "assistant",
            text = "Звоню маме.",
            toolsUsed = listOf("call_contact"),
            timestamp = 1,
        )
        assertEquals("Звоню маме.", ChatMemoryStore.contentForLlm(withTools))
        assertFalse(ChatMemoryStore.contentForLlm(withTools).contains("[tools_used:"))

        val legacy = ChatTurn(
            id = "2",
            role = "assistant",
            text = "Открываю Телеграм.\n[past_action_completed — x]",
            timestamp = 2,
        )
        assertEquals("Открываю Телеграм.", ChatMemoryStore.contentForLlm(legacy))
    }

    @Test
    fun legacyMemoryJson_loadsWithDefaults() {
        val dir = tmp.newFolder("legacy-memory")
        val history = File(dir, ChatMemoryStore.HISTORY_FILE_NAME)
        val memory = File(dir, ChatMemoryStore.MEMORY_FILE_NAME)
        history.writeText("""{"turns":[]}""")
        memory.writeText(
            """
            {
              "facts": [
                {
                  "id": "legacy-1",
                  "text": "жена Надя",
                  "createdAt": 1700000000000
                }
              ]
            }
            """.trimIndent(),
        )
        val store = ChatMemoryStore(history, memory)
        val fact = store.facts.value.single()
        assertEquals("legacy-1", fact.id)
        assertEquals("жена Надя", fact.text)
        assertEquals(MemoryFactCategory.OTHER, fact.category)
        assertEquals(MemoryFactSource.MANUAL, fact.source)
        assertEquals(1_700_000_000_000L, fact.createdAt)
        assertEquals(1_700_000_000_000L, fact.updatedAt)
    }

    @Test
    fun addFact_dedupesByNormalizedText_andPreservesManualSource() {
        val s = store()
        val first = s.addFact(
            text = "Любимый цвет синий",
            category = MemoryFactCategory.PREFERENCES,
            source = MemoryFactSource.MANUAL,
            createdAt = 10L,
        )
        val second = s.addFact(
            text = "любимый цвет синий",
            category = MemoryFactCategory.PREFERENCES,
            source = MemoryFactSource.AUTO,
            createdAt = 20L,
        )
        assertEquals(1, s.facts.value.size)
        assertEquals(first.id, second.id)
        assertEquals(MemoryFactSource.MANUAL, second.source)
        assertEquals(20L, second.updatedAt)
    }

    @Test
    fun updateFactById_bumpsUpdatedAt_andCategory() {
        val s = store()
        val fact = s.addFact("старое", createdAt = 1L)
        val updated = s.updateFactById(
            id = fact.id,
            text = "новое",
            category = MemoryFactCategory.HABITS,
            nowMs = 99L,
        )
        assertEquals("новое", updated!!.text)
        assertEquals(MemoryFactCategory.HABITS, updated.category)
        assertEquals(99L, updated.updatedAt)
        assertEquals(1L, updated.createdAt)
    }

    @Test
    fun memoryFactsForPrompt_sortsByFreshnessAndCaps() {
        val s = store()
        repeat(45) { i ->
            s.addFact("факт $i", createdAt = i.toLong())
        }
        val prompt = s.memoryFactsForPrompt(limit = 40)
        assertEquals(40, prompt.size)
        assertEquals("факт 44", prompt.first())
        assertEquals("факт 5", prompt.last())
        assertFalse(prompt.any { it == "факт 0" })
    }
}
