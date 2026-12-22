package ru.vox.assistant.data

import android.content.Context
import java.io.File
import java.util.UUID
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ru.vox.core.agent.AssistantMetaTags
import ru.vox.core.llm.ChatMessage

/**
 * Persistent conversation history and durable user memory facts.
 * Thread-safe; backed by JSON files under the app files directory.
 */
class ChatMemoryStore(
    private val historyFile: File,
    private val memoryFile: File,
) {
    constructor(context: Context) : this(
        historyFile = File(context.filesDir, HISTORY_FILE_NAME),
        memoryFile = File(context.filesDir, MEMORY_FILE_NAME),
    )

    private val lock = ReentrantLock()
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    private val _messages = MutableStateFlow<List<ChatTurn>>(emptyList())
    val messages: StateFlow<List<ChatTurn>> = _messages.asStateFlow()

    private val _facts = MutableStateFlow<List<MemoryFact>>(emptyList())
    val facts: StateFlow<List<MemoryFact>> = _facts.asStateFlow()

    init {
        lock.withLock {
            _messages.value = loadHistory().map { stripTurnForDisplay(it) }
            _facts.value = loadFacts()
        }
    }

    fun appendTurn(
        role: String,
        text: String,
        toolSummary: String? = null,
        toolsUsed: List<String> = emptyList(),
        timestamp: Long = System.currentTimeMillis(),
    ): ChatTurn {
        val turn = ChatTurn(
            id = UUID.randomUUID().toString(),
            role = role,
            text = AssistantMetaTags.strip(text),
            toolSummary = toolSummary,
            toolsUsed = toolsUsed,
            timestamp = timestamp,
        )
        lock.withLock {
            val next = (_messages.value + turn).takeLast(MAX_STORED_TURNS)
            _messages.value = next
            persistHistory(next)
        }
        return turn
    }

    fun clearChat() {
        lock.withLock {
            _messages.value = emptyList()
            persistHistory(emptyList())
        }
    }

    fun addFact(text: String, createdAt: Long = System.currentTimeMillis()): MemoryFact {
        val fact = MemoryFact(
            id = UUID.randomUUID().toString(),
            text = text.trim(),
            createdAt = createdAt,
        )
        lock.withLock {
            val next = _facts.value + fact
            _facts.value = next
            persistFacts(next)
        }
        return fact
    }

    fun forgetFact(idOrText: String): Boolean {
        val needle = idOrText.trim()
        if (needle.isEmpty()) return false
        return lock.withLock {
            val before = _facts.value
            val next = before.filterNot { fact ->
                fact.id == needle ||
                    fact.text.equals(needle, ignoreCase = true) ||
                    fact.text.contains(needle, ignoreCase = true)
            }
            if (next.size == before.size) return@withLock false
            _facts.value = next
            persistFacts(next)
            true
        }
    }

    fun deleteFactById(id: String): Boolean {
        return lock.withLock {
            val before = _facts.value
            val next = before.filterNot { it.id == id }
            if (next.size == before.size) return@withLock false
            _facts.value = next
            persistFacts(next)
            true
        }
    }

    fun editFact(id: String, text: String): MemoryFact? {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return null
        return lock.withLock {
            val index = _facts.value.indexOfFirst { it.id == id }
            if (index < 0) return@withLock null
            val updated = _facts.value[index].copy(text = cleaned)
            val next = _facts.value.toMutableList().also { it[index] = updated }
            _facts.value = next
            persistFacts(next)
            updated
        }
    }

    /**
     * Last [limit] turns as LLM [ChatMessage]s (user/assistant only).
     * Does NOT inject `[tools_used:…]` / `[past_action_completed…]` into content —
     * those tags taught DeepSeek to hallucinate fake tool use in plain text.
     * Legacy tags are stripped if present in stored history.
     */
    fun recentMessagesForLlm(limit: Int = DEFAULT_CONTEXT_WINDOW): List<ChatMessage> {
        val turns = lock.withLock { _messages.value.takeLast(limit) }
        return turns.mapNotNull { turn ->
            when (turn.role) {
                ROLE_USER -> ChatMessage(
                    role = turn.role,
                    content = AssistantMetaTags.strip(turn.text),
                )
                ROLE_ASSISTANT -> ChatMessage(
                    role = turn.role,
                    content = contentForLlm(turn),
                )
                else -> null
            }
        }
    }

    fun memoryFactsForPrompt(): List<String> =
        lock.withLock { _facts.value.map { it.text } }

    fun formatMemoryForPrompt(): String {
        val facts = memoryFactsForPrompt()
        if (facts.isEmpty()) return "Сохранённых фактов о пользователе пока нет."
        return facts.joinToString(separator = "\n") { "- $it" }
    }

    private fun loadHistory(): List<ChatTurn> {
        if (!historyFile.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<ChatHistoryFile>(historyFile.readText()).turns
        }.getOrDefault(emptyList())
    }

    private fun loadFacts(): List<MemoryFact> {
        if (!memoryFile.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<MemoryFile>(memoryFile.readText()).facts
        }.getOrDefault(emptyList())
    }

    private fun persistHistory(turns: List<ChatTurn>) {
        historyFile.parentFile?.mkdirs()
        historyFile.writeText(json.encodeToString(ChatHistoryFile(turns)))
    }

    private fun persistFacts(facts: List<MemoryFact>) {
        memoryFile.parentFile?.mkdirs()
        memoryFile.writeText(json.encodeToString(MemoryFile(facts)))
    }

    companion object {
        const val HISTORY_FILE_NAME = "chat_history.json"
        const val MEMORY_FILE_NAME = "memory.json"
        const val MAX_STORED_TURNS = 200
        const val DEFAULT_CONTEXT_WINDOW = 20
        const val ROLE_USER = "user"
        const val ROLE_ASSISTANT = "assistant"

        /**
         * Content sent to the LLM for an assistant turn.
         * Plain text only — never append meta tags about past tools.
         */
        fun contentForLlm(turn: ChatTurn): String = AssistantMetaTags.strip(turn.text)

        /** @deprecated Use [contentForLlm]; kept for binary compatibility in tests. */
        @Deprecated(
            message = "Meta tags must not be injected into LLM history",
            replaceWith = ReplaceWith("contentForLlm(turn)"),
        )
        fun annotateAssistantForLlm(turn: ChatTurn): String = contentForLlm(turn)

        private fun stripTurnForDisplay(turn: ChatTurn): ChatTurn {
            val cleaned = AssistantMetaTags.strip(turn.text)
            return if (cleaned == turn.text) turn else turn.copy(text = cleaned)
        }
    }
}

@Serializable
data class ChatTurn(
    val id: String,
    val role: String,
    val text: String,
    val toolSummary: String? = null,
    val toolsUsed: List<String> = emptyList(),
    val timestamp: Long,
)

@Serializable
data class MemoryFact(
    val id: String,
    val text: String,
    val createdAt: Long,
)

@Serializable
private data class ChatHistoryFile(val turns: List<ChatTurn> = emptyList())

@Serializable
private data class MemoryFile(val facts: List<MemoryFact> = emptyList())
