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
import ru.vox.core.agent.PseudoToolNarration
import ru.vox.core.data.storage.StorageDispatchers
import ru.vox.core.data.storage.StorageLoadState
import ru.vox.core.llm.ChatMessage

/**
 * Persistent conversation history and durable user memory facts.
 * Thread-safe; backed by JSON files under the app files directory.
 */
@javax.inject.Singleton
class ChatMemoryStore(
    private val historyFile: File,
    private val memoryFile: File,
    private val storageDispatchers: StorageDispatchers = StorageDispatchers(),
) {
    @javax.inject.Inject
    constructor(
        @dagger.hilt.android.qualifiers.ApplicationContext context: Context,
        storageDispatchers: StorageDispatchers = StorageDispatchers(),
    ) : this(
        historyFile = File(context.filesDir, HISTORY_FILE_NAME),
        memoryFile = File(context.filesDir, MEMORY_FILE_NAME),
        storageDispatchers = storageDispatchers,
    )

    private val lock = ReentrantLock()
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    private val _loadState = MutableStateFlow<StorageLoadState>(StorageLoadState.Loading)
    val loadState: StateFlow<StorageLoadState> = _loadState.asStateFlow()

    private val _messages = MutableStateFlow<List<ChatTurn>>(emptyList())
    val messages: StateFlow<List<ChatTurn>> = _messages.asStateFlow()

    private val _facts = MutableStateFlow<List<MemoryFact>>(emptyList())
    val facts: StateFlow<List<MemoryFact>> = _facts.asStateFlow()

    suspend fun load() = storageDispatchers.onIo {
        lock.withLock {
            _loadState.value = StorageLoadState.Loading
            readLocked()
        }
    }

    private fun bootstrapLocked() {
        val rawHistory = loadHistory()
        val cleanedHistory = rawHistory.map { stripTurnForDisplay(it) }
        val facts = loadFacts().map { normalizeFact(it) }
        // Rewrite poisoned assistant lines so the user does not need to clear chat.
        if (cleanedHistory != rawHistory) {
            persistHistory(cleanedHistory)
        }
        _messages.value = cleanedHistory
        _facts.value = facts
    }

    private fun readLocked() {
        try {
            bootstrapLocked()
            _loadState.value = StorageLoadState.Ready
        } catch (failure: Exception) {
            _loadState.value = StorageLoadState.Failed(failure.javaClass.simpleName)
        }
    }

    private fun ensureBootstrappedLocked() {
        if (_loadState.value !is StorageLoadState.Ready) readLocked()
        check(_loadState.value is StorageLoadState.Ready) { "Cannot modify an unreadable store" }
    }

    /** Suspend path for UI / coroutine callers (roadmap 10). */
    private suspend fun <T> onDiskAsync(block: () -> T): T = storageDispatchers.onIo {
        lock.withLock {
            ensureBootstrappedLocked()
            block()
        }
    }

    private suspend fun recordIfReadable(block: () -> Unit) = storageDispatchers.onIo {
        lock.withLock {
            if (_loadState.value !is StorageLoadState.Ready) readLocked()
            // History is best effort. Never replace unreadable history or abort the agent.
            if (_loadState.value is StorageLoadState.Ready) block()
        }
    }

    suspend fun appendTurn(
        role: String,
        text: String,
        toolSummary: String? = null,
        toolsUsed: List<String> = emptyList(),
        timestamp: Long = System.currentTimeMillis(),
    ): ChatTurn {
        val turn = ChatTurn(
            id = UUID.randomUUID().toString(),
            role = role,
            text = sanitizeStoredText(role, text),
            toolSummary = toolSummary,
            toolsUsed = toolsUsed,
            timestamp = timestamp,
        )
        // Durable commit: isolate from short-lived collector cancellation.
        kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
            recordIfReadable {
                val next = (_messages.value + turn).takeLast(MAX_STORED_TURNS)
                persistHistory(next)
                _messages.value = next
            }
        }
        return turn
    }

    suspend fun clearChat() {
        onDiskAsync {
            persistHistory(emptyList())
            _messages.value = emptyList()
        }
    }

    suspend fun addFact(
        text: String,
        createdAt: Long = System.currentTimeMillis(),
        category: MemoryFactCategory = MemoryFactCategory.OTHER,
        source: MemoryFactSource = MemoryFactSource.MANUAL,
    ): MemoryFact {
        val cleaned = text.trim()
        return onDiskAsync {
            if (cleaned.isNotEmpty()) {
                val normalized = normalizeFactText(cleaned)
                val existingIndex = _facts.value.indexOfFirst {
                    normalizeFactText(it.text) == normalized
                }
                if (existingIndex >= 0) {
                    val current = _facts.value[existingIndex]
                    val updated = current.copy(
                        text = cleaned,
                        category = category,
                        // Keep MANUAL if the user previously wrote it.
                        source = if (current.source == MemoryFactSource.MANUAL) {
                            MemoryFactSource.MANUAL
                        } else {
                            source
                        },
                        updatedAt = createdAt,
                    )
                    val next = _facts.value.toMutableList().also { it[existingIndex] = updated }
                    persistFacts(next)
                    _facts.value = next
                    return@onDiskAsync updated
                }
            }
            val fact = MemoryFact(
                id = UUID.randomUUID().toString(),
                text = cleaned,
                createdAt = createdAt,
                category = category,
                source = source,
                updatedAt = createdAt,
            )
            val next = _facts.value + fact
            persistFacts(next)
            _facts.value = next
            fact
        }
    }

    suspend fun forgetFact(idOrText: String): Boolean {
        val needle = idOrText.trim()
        if (needle.isEmpty()) return false
        return onDiskAsync {
            val before = _facts.value
            val next = before.filterNot { fact ->
                fact.id == needle ||
                    fact.text.equals(needle, ignoreCase = true) ||
                    fact.text.contains(needle, ignoreCase = true)
            }
            if (next.size == before.size) return@onDiskAsync false
            persistFacts(next)
            _facts.value = next
            true
        }
    }

    suspend fun deleteFactById(id: String, expectedUpdatedAt: Long? = null): Boolean {
        return onDiskAsync {
            val before = _facts.value
            val next = before.filterNot {
                it.id == id && (expectedUpdatedAt == null || it.updatedAt == expectedUpdatedAt)
            }
            if (next.size == before.size) return@onDiskAsync false
            persistFacts(next)
            _facts.value = next
            true
        }
    }

    suspend fun editFact(
        id: String,
        text: String,
        category: MemoryFactCategory? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): MemoryFact? {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return null
        return updateFactById(
            id = id,
            text = cleaned,
            category = category,
            nowMs = nowMs,
        )
    }

    /**
     * Update an existing fact by id. Blank [text] leaves text unchanged when null;
     * empty trimmed text is rejected. Dedupes against other facts by normalized text.
     */
    suspend fun updateFactById(
        id: String,
        text: String? = null,
        category: MemoryFactCategory? = null,
        source: MemoryFactSource? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): MemoryFact? {
        return onDiskAsync {
            val index = _facts.value.indexOfFirst { it.id == id }
            if (index < 0) return@onDiskAsync null
            val current = _facts.value[index]
            val cleanedText = text?.trim()
            if (cleanedText != null && cleanedText.isEmpty()) return@onDiskAsync null
            val nextText = cleanedText ?: current.text
            val normalized = normalizeFactText(nextText)
            val duplicate = _facts.value.any {
                it.id != id && normalizeFactText(it.text) == normalized
            }
            if (duplicate) {
                // Prefer keeping the updated text on this id: drop the other duplicate.
                val withoutDupes = _facts.value.filterNot {
                    it.id != id && normalizeFactText(it.text) == normalized
                }.toMutableList()
                val idx = withoutDupes.indexOfFirst { it.id == id }
                if (idx < 0) return@onDiskAsync null
                val updated = withoutDupes[idx].copy(
                    text = nextText,
                    category = category ?: withoutDupes[idx].category,
                    source = source ?: withoutDupes[idx].source,
                    updatedAt = nowMs,
                )
                withoutDupes[idx] = updated
                persistFacts(withoutDupes)
                _facts.value = withoutDupes
                return@onDiskAsync updated
            }
            val updated = current.copy(
                text = nextText,
                category = category ?: current.category,
                source = source ?: current.source,
                updatedAt = nowMs,
            )
            val next = _facts.value.toMutableList().also { it[index] = updated }
            persistFacts(next)
            _facts.value = next
            updated
        }
    }

    /**
     * Recent turns as LLM [ChatMessage]s (user/assistant only).
     *
     * Safety filters (UI / memory dump keep the full stored history):
     * - Session recency: drops turns from a prior session when the gap to [nowMs]
     *   or between consecutive turns exceeds [maxGapMs] (default 15 minutes).
     * - Orphan strip: drops unanswered prior `user` turns (no following `assistant`),
     *   so cancelled/timed-out commands cannot be re-executed on the next request.
     *
     * Does NOT inject `[tools_used:…]` / `[past_action_completed…]` into content —
     * those tags taught DeepSeek to hallucinate fake tool use in plain text.
     * Legacy tags are stripped if present in stored history.
     */
    fun recentMessagesForLlm(
        limit: Int = DEFAULT_CONTEXT_WINDOW,
        nowMs: Long = System.currentTimeMillis(),
        maxGapMs: Long = LLM_SESSION_MAX_GAP_MS,
    ): List<ChatMessage> {
        val turns = _messages.value
        return selectTurnsForLlm(
            turns = turns,
            limit = limit,
            nowMs = nowMs,
            maxGapMs = maxGapMs,
        ).mapNotNull { turn ->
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

    /** Compact fact texts for the system prompt (fresh-first, capped). */
    fun memoryFactsForPrompt(limit: Int = MAX_FACTS_FOR_PROMPT): List<String> = _facts.value
        .sortedByDescending { it.updatedAt }
        .take(limit.coerceAtLeast(0))
        .map { it.text }

    /** Compact id+text snapshot for auto-extract prompts. */
    fun factsSnapshotForExtract(limit: Int = MAX_FACTS_FOR_PROMPT): List<MemoryFactRef> =
        _facts.value
            .sortedByDescending { it.updatedAt }
            .take(limit.coerceAtLeast(0))
            .map { MemoryFactRef(id = it.id, text = it.text) }

    fun formatMemoryForPrompt(): String {
        val facts = memoryFactsForPrompt()
        if (facts.isEmpty()) return "Сохранённых фактов о пользователе пока нет."
        return facts.joinToString(separator = "\n") { "- $it" }
    }

    private fun loadHistory(): List<ChatTurn> {
        if (!historyFile.exists()) return emptyList()
        return json.decodeFromString<ChatHistoryFile>(historyFile.readText()).turns
    }

    private fun loadFacts(): List<MemoryFact> {
        if (!memoryFile.exists()) return emptyList()
        return json.decodeFromString<MemoryFile>(memoryFile.readText()).facts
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
        const val MAX_FACTS_FOR_PROMPT = 40

        /** Max idle gap before prior turns are treated as a stale session for the LLM. */
        const val LLM_SESSION_MAX_GAP_MS: Long = 15L * 60L * 1000L
        const val ROLE_USER = "user"
        const val ROLE_ASSISTANT = "assistant"

        fun normalizeFactText(text: String): String =
            text.trim().lowercase().replace(Regex("""\s+"""), " ")

        fun normalizeFact(fact: MemoryFact): MemoryFact {
            val updatedAt = if (fact.updatedAt <= 0L) fact.createdAt else fact.updatedAt
            return if (updatedAt == fact.updatedAt) fact else fact.copy(updatedAt = updatedAt)
        }

        /**
         * Pure policy for LLM context: session recency + completed user→assistant pairs only.
         * Does not mutate stored UI history.
         */
        fun selectTurnsForLlm(
            turns: List<ChatTurn>,
            limit: Int = DEFAULT_CONTEXT_WINDOW,
            nowMs: Long,
            maxGapMs: Long = LLM_SESSION_MAX_GAP_MS,
        ): List<ChatTurn> {
            if (limit <= 0 || turns.isEmpty()) return emptyList()
            val roleFiltered = turns.filter {
                it.role == ROLE_USER || it.role == ROLE_ASSISTANT
            }
            if (roleFiltered.isEmpty()) return emptyList()

            // Entire prior window is stale relative to the current request.
            val newestTs = roleFiltered.last().timestamp
            if (nowMs - newestTs > maxGapMs) return emptyList()

            var sessionStart = 0
            for (i in roleFiltered.lastIndex downTo 1) {
                val gap = roleFiltered[i].timestamp - roleFiltered[i - 1].timestamp
                if (gap > maxGapMs) {
                    sessionStart = i
                    break
                }
            }
            val session = roleFiltered.subList(sessionStart, roleFiltered.size)

            // Keep only completed user → assistant pairs; drop orphaned users / lone assistants.
            val paired = ArrayList<ChatTurn>(session.size)
            var i = 0
            while (i < session.size) {
                val turn = session[i]
                if (turn.role == ROLE_USER) {
                    val next = session.getOrNull(i + 1)
                    if (next != null && next.role == ROLE_ASSISTANT) {
                        paired += turn
                        paired += next
                        i += 2
                    } else {
                        i += 1 // orphaned user — never feed to the LLM
                    }
                } else {
                    i += 1 // unpaired assistant
                }
            }

            // Preserve complete pairs when slicing the window (even message count).
            val evenLimit = limit - (limit % 2)
            if (evenLimit <= 0) return emptyList()
            return paired.takeLast(evenLimit)
        }

        /**
         * Content sent to the LLM for an assistant turn.
         * Plain text only — never append meta tags about past tools,
         * and never feed raw `click 27` / similar dumps that teach pseudo tool calls.
         */
        fun contentForLlm(turn: ChatTurn): String = sanitizeStoredText(turn.role, turn.text)

        /** @deprecated Use [contentForLlm]; kept for binary compatibility in tests. */
        @Deprecated(
            message = "Meta tags must not be injected into LLM history",
            replaceWith = ReplaceWith("contentForLlm(turn)"),
        )
        fun annotateAssistantForLlm(turn: ChatTurn): String = contentForLlm(turn)

        fun sanitizeStoredText(role: String, text: String): String {
            val stripped = AssistantMetaTags.strip(text)
            return if (role == ROLE_ASSISTANT) {
                PseudoToolNarration.sanitizeForChat(stripped)
            } else {
                stripped
            }
        }

        private fun stripTurnForDisplay(turn: ChatTurn): ChatTurn {
            val cleaned = sanitizeStoredText(turn.role, turn.text)
            return if (cleaned == turn.text) turn else turn.copy(text = cleaned)
        }
    }
}

@Serializable
enum class MemoryFactCategory {
    PEOPLE,
    PREFERENCES,
    HABITS,
    OTHER,
}

@Serializable
enum class MemoryFactSource {
    MANUAL,
    AUTO,
}

@Serializable
data class MemoryFact(
    val id: String,
    val text: String,
    val createdAt: Long,
    val category: MemoryFactCategory = MemoryFactCategory.OTHER,
    val source: MemoryFactSource = MemoryFactSource.MANUAL,
    val updatedAt: Long = createdAt,
)

/** Compact ref for auto-extract prompts (id + text only). */
data class MemoryFactRef(val id: String, val text: String)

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
private data class ChatHistoryFile(val turns: List<ChatTurn> = emptyList())

@Serializable
private data class MemoryFile(val facts: List<MemoryFact> = emptyList())
