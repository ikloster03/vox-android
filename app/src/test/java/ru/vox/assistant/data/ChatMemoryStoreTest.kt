package ru.vox.assistant.data

import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ChatMemoryStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun store(): ChatMemoryStore = runBlocking {
        val dir = tmp.newFolder("vox")
        ChatMemoryStore(
            historyFile = File(dir, ChatMemoryStore.HISTORY_FILE_NAME),
            memoryFile = File(dir, ChatMemoryStore.MEMORY_FILE_NAME),
        ).also { it.load() }
    }

    @Test
    fun failedFactReadPreservesBothSnapshotsAndDoesNotRewriteHistory() = runBlocking {
        val history = File(tmp.root, "history")
        val memory = File(tmp.root, "facts")
        val store = ChatMemoryStore(history, memory)
        store.appendTurn("user", "prior")
        store.addFact("keep")
        val original = memory.readText()
        memory.writeText("{invalid")
        history.writeText("""{"turns":[]}""")
        store.load()
        assertTrue(store.loadState.value is ru.vox.core.data.storage.StorageLoadState.Failed)
        assertEquals("keep", store.facts.value.single().text)
        assertEquals("prior", store.messages.value.single().text)
        store.appendTurn("user", "next")
        assertEquals("""{"turns":[]}""", history.readText())
        memory.writeText(original)
        store.load()
        assertTrue(store.messages.value.isEmpty())
    }

    @Test
    fun persistsTurnsAcrossReload() = runBlocking {
        val dir = tmp.newFolder("persist")
        val history = File(dir, ChatMemoryStore.HISTORY_FILE_NAME)
        val memory = File(dir, ChatMemoryStore.MEMORY_FILE_NAME)
        val first = runBlocking { ChatMemoryStore(history, memory).also { it.load() } }
        first.appendTurn("user", "привет")
        first.appendTurn("assistant", "здравствуйте")

        val second = runBlocking { ChatMemoryStore(history, memory).also { it.load() } }
        assertEquals(2, second.messages.value.size)
        assertEquals("привет", second.messages.value[0].text)
        assertEquals("здравствуйте", second.messages.value[1].text)
    }

    @Test
    fun persistsToolsUsedButDoesNotInjectTagsIntoLlmHistory() = runBlocking {
        val dir = tmp.newFolder("tools")
        val history = File(dir, ChatMemoryStore.HISTORY_FILE_NAME)
        val memory = File(dir, ChatMemoryStore.MEMORY_FILE_NAME)
        val first = runBlocking { ChatMemoryStore(history, memory).also { it.load() } }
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

        val again = runBlocking { ChatMemoryStore(history, memory).also { it.load() } }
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
        val store = runBlocking { ChatMemoryStore(history, memory).also { it.load() } }
        assertEquals(3, store.messages.value.size)
        assertEquals("Звоню маме.", store.messages.value[1].text)
        assertEquals("Открываю Телеграм.", store.messages.value[2].text)

        // Timestamps in the fixture are tiny; anchor nowMs so recency keeps the session.
        val llm = store.recentMessagesForLlm(nowMs = 3L)
        assertTrue(llm.none { it.content!!.contains("[tools_used:") })
        assertTrue(llm.none { it.content!!.contains("past_action_completed") })
        assertEquals("Звоню маме.", llm[1].content)
    }

    @Test
    fun appendTurnStripsHallucinatedMetaTags() = runBlocking {
        val s = store()
        s.appendTurn("user", "открой заметки")
        s.appendTurn(
            "assistant",
            "Заметки открыты. [tools_used: open_app]",
        )
        assertEquals("Заметки открыты.", s.messages.value.last().text)
        assertEquals("Заметки открыты.", s.recentMessagesForLlm().last().content)
    }

    @Test
    fun appendTurnAndLlmContextSanitizeRawClickCommands() = runBlocking {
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
    fun appendTurnSanitizesErrorNodeRequiredStepGlue() = runBlocking {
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
        assertTrue(
            stored.contains("Часы") || stored.contains("шаги") || stored.contains("устройстве"),
        )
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
        val store = runBlocking { ChatMemoryStore(history, memory).also { it.load() } }
        assertEquals(2, store.messages.value.size)
        assertFalse(store.messages.value[1].text.contains("click"))
        val llm = store.recentMessagesForLlm(nowMs = 2L)
        assertFalse(llm.last().content!!.contains("click"))
        // File rewritten without raw commands.
        assertFalse(history.readText().contains("click 27"))
    }

    @Test
    fun contextWindowSlicesLastN() = runBlocking {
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
    fun recentMessagesForLlm_stripsOrphanedUserBeforeAlarmRequest() = runBlocking {
        val s = store()
        val t0 = 1_000_000L
        // Cancelled/timed-out turn left an orphan (0.17.1) — no assistant reply.
        s.appendTurn("user", "Позвони моей жене", timestamp = t0)

        // seedHistory() runs BEFORE the current user turn is recorded.
        val llm = s.recentMessagesForLlm(nowMs = t0 + 60_000L)
        assertTrue(
            "orphaned call must not be sent to the LLM",
            llm.none { it.content == "Позвони моей жене" },
        )
        assertTrue(llm.isEmpty())
        // UI history still shows the orphan for the user.
        assertEquals(1, s.messages.value.size)
        assertEquals("Позвони моей жене", s.messages.value[0].text)
    }

    @Test
    fun recentMessagesForLlm_stripsMultipleConsecutiveOrphans() {
        val now = 5_000_000L
        val turns = listOf(
            turn("u1", "user", "Позвони маме", now - 120_000L),
            turn("u2", "user", "Позвони жене", now - 90_000L),
            turn("u3", "user", "Напиши Наде", now - 60_000L),
        )
        val selected = ChatMemoryStore.selectTurnsForLlm(turns, limit = 20, nowMs = now)
        assertTrue(selected.isEmpty())
    }

    @Test
    fun recentMessagesForLlm_excludesStaleCompletedSessionOver15Minutes() {
        val now = 10_000_000L
        // Newest prior turn is more than 15 minutes before now (clearly over the cutoff).
        val stale = now - ChatMemoryStore.LLM_SESSION_MAX_GAP_MS - 60_000L
        val turns = listOf(
            turn("u1", "user", "Позвони моей жене", stale),
            turn("a1", "assistant", "Звоню жене.", stale + 1_000L),
        )
        val selected = ChatMemoryStore.selectTurnsForLlm(turns, limit = 20, nowMs = now)
        assertTrue(
            "completed but hours-old session must not enter LLM context",
            selected.isEmpty(),
        )
        // Stored UI history would still hold both — selectTurnsForLlm does not mutate.
        assertEquals(2, turns.size)
    }

    @Test
    fun recentMessagesForLlm_keepsFreshMultiTurnPairsWithin15Minutes() {
        val now = 20_000_000L
        val turns = listOf(
            turn("u1", "user", "Найди контакт Жена", now - 10 * 60_000L),
            turn("a1", "assistant", "Нашла Жена ❤️.", now - 10 * 60_000L + 2_000L),
            turn("u2", "user", "Поставь будильник на 17:30", now - 2 * 60_000L),
            turn("a2", "assistant", "Будильник на 17:30 поставлен.", now - 2 * 60_000L + 3_000L),
        )
        val selected = ChatMemoryStore.selectTurnsForLlm(turns, limit = 20, nowMs = now)
        assertEquals(4, selected.size)
        assertEquals("Найди контакт Жена", selected[0].text)
        assertEquals("Будильник на 17:30 поставлен.", selected[3].text)
    }

    @Test
    fun recentMessagesForLlm_cutsAtConsecutiveGapOver15Minutes() {
        val now = 30_000_000L
        val old = now - 40 * 60_000L
        val recent = now - 3 * 60_000L
        val turns = listOf(
            turn("u0", "user", "Старый запрос", old),
            turn("a0", "assistant", "Старый ответ.", old + 1_000L),
            turn("u1", "user", "Свежий запрос", recent),
            turn("a1", "assistant", "Свежий ответ.", recent + 1_000L),
        )
        val selected = ChatMemoryStore.selectTurnsForLlm(turns, limit = 20, nowMs = now)
        assertEquals(2, selected.size)
        assertEquals("Свежий запрос", selected[0].text)
        assertEquals("Свежий ответ.", selected[1].text)
    }

    @Test
    fun recentMessagesForLlm_keepsCompletedPairButDropsTrailingOrphan() {
        val now = 40_000_000L
        val turns = listOf(
            turn("u1", "user", "Который час?", now - 5 * 60_000L),
            turn("a1", "assistant", "Сейчас 19:20.", now - 5 * 60_000L + 500L),
            turn("u2", "user", "Позвони моей жене", now - 60_000L),
        )
        val selected = ChatMemoryStore.selectTurnsForLlm(turns, limit = 20, nowMs = now)
        assertEquals(2, selected.size)
        assertEquals("Который час?", selected[0].text)
        assertEquals("Сейчас 19:20.", selected[1].text)
        assertTrue(selected.none { it.text == "Позвони моей жене" })
    }

    @Test
    fun cancelledMarkerPair_doesNotLeaveOrphanForNextSeed() = runBlocking {
        val s = store()
        val t0 = 50_000_000L
        s.appendTurn("user", "Позвони моей жене", timestamp = t0)
        s.appendTurn(
            role = "assistant",
            text = "Отменено.",
            toolSummary = "cancelled",
            timestamp = t0 + 60_000L,
        )
        // Next request arrives 2+ hours later — stale session excluded entirely.
        val later = t0 + 3 * 60 * 60_000L
        assertTrue(s.recentMessagesForLlm(nowMs = later).isEmpty())
        // Same-session follow-up still sees a completed (cancelled) pair, not an open call.
        val sameSession = s.recentMessagesForLlm(nowMs = t0 + 90_000L)
        assertEquals(2, sameSession.size)
        assertEquals("Отменено.", sameSession[1].content)
        assertTrue(s.messages.value.any { it.text == "Позвони моей жене" })
    }

    @Test
    fun selectTurnsForLlm_preservesUiHistoryIndependently() = runBlocking {
        val s = store()
        val t0 = 60_000_000L
        s.appendTurn("user", "Позвони моей жене", timestamp = t0)
        s.appendTurn("user", "Поставь будильник на 20:23", timestamp = t0 + 2 * 60 * 60_000L)
        assertEquals(2, s.messages.value.size)
        assertTrue(s.recentMessagesForLlm(nowMs = t0 + 2 * 60 * 60_000L).isEmpty())
        assertEquals(2, s.messages.value.size)
    }

    private fun turn(id: String, role: String, text: String, ts: Long) = ChatTurn(
        id = id,
        role = role,
        text = text,
        timestamp = ts,
    )

    @Test
    fun memoryAddAndDelete() = runBlocking {
        val s = store()
        val fact = s.addFact("моя жена Надя")
        assertEquals(1, s.facts.value.size)
        assertTrue(s.formatMemoryForPrompt().contains("Надя"))
        assertTrue(s.deleteFactById(fact.id))
        assertTrue(s.facts.value.isEmpty())
    }

    @Test
    fun editedFactRejectsStaleDeletion() = runBlocking {
        val s = store()
        val fact = s.addFact("старый факт")
        s.editFact(fact.id, "новый факт", nowMs = fact.updatedAt + 1)
        assertFalse(s.deleteFactById(fact.id, expectedUpdatedAt = fact.updatedAt))
        assertEquals("новый факт", s.facts.value.single().text)
    }

    @Test
    fun memoryEditFact_updatesSameId() = runBlocking {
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
    fun forgetByTextFragment() = runBlocking {
        val s = store()
        s.addFact("любимый цвет синий")
        assertTrue(s.forgetFact("синий"))
        assertFalse(s.forgetFact("синий"))
    }

    @Test
    fun clearChatKeepsMemory() = runBlocking {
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
        val store = runBlocking { ChatMemoryStore(history, memory).also { it.load() } }
        val fact = store.facts.value.single()
        assertEquals("legacy-1", fact.id)
        assertEquals("жена Надя", fact.text)
        assertEquals(MemoryFactCategory.OTHER, fact.category)
        assertEquals(MemoryFactSource.MANUAL, fact.source)
        assertEquals(1_700_000_000_000L, fact.createdAt)
        assertEquals(1_700_000_000_000L, fact.updatedAt)
    }

    @Test
    fun addFact_dedupesByNormalizedText_andPreservesManualSource() = runBlocking {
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
    fun updateFactById_bumpsUpdatedAt_andCategory() = runBlocking {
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
    fun memoryFactsForPrompt_sortsByFreshnessAndCaps() = runBlocking {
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
