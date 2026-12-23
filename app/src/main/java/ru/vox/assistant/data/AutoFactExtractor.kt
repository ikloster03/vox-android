package ru.vox.assistant.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import ru.vox.core.debug.VoxDebugLog
import ru.vox.core.llm.ChatMessage
import ru.vox.core.llm.LlmProvider
import ru.vox.core.llm.LlmRequest
import ru.vox.core.llm.LlmResult

/**
 * Background LLM-backed extractor of durable user facts from completed dialog turns.
 * Never blocks the user-facing reply / TTS path.
 */
class AutoFactExtractor(
    private val memory: ChatMemoryStore,
    private val llmProvider: () -> LlmProvider,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val nowMs: () -> Long = { System.currentTimeMillis() },
) {
    fun scheduleAfterTurn(userText: String, assistantText: String) {
        scope.launch {
            runCatching {
                extractAndApply(userText = userText, assistantText = assistantText)
            }.onFailure { err ->
                VoxDebugLog.w(TAG, "Memory: auto-extract failed: ${err.message}")
            }
        }
    }

    suspend fun extractAndApply(userText: String, assistantText: String): ExtractOutcome =
        withContext(Dispatchers.IO) {
            val user = userText.trim()
            val assistant = assistantText.trim()
            if (!shouldRun(user, assistant)) {
                VoxDebugLog.i(TAG, "Memory: auto-extract skip")
                return@withContext ExtractOutcome.Skipped
            }
            val llm = llmProvider()
            if (isLocalStub(llm)) {
                VoxDebugLog.i(TAG, "Memory: auto-extract skip")
                return@withContext ExtractOutcome.Skipped
            }
            val snapshot = memory.factsSnapshotForExtract()
            val ops = requestOps(llm, user, assistant, snapshot)
            if (ops.isEmpty()) {
                VoxDebugLog.i(TAG, "Memory: auto-extract skip")
                return@withContext ExtractOutcome.Skipped
            }
            val applied = applyOps(ops)
            if (applied == 0) {
                VoxDebugLog.i(TAG, "Memory: auto-extract skip")
                ExtractOutcome.Skipped
            } else {
                ExtractOutcome.Applied(applied)
            }
        }

    fun shouldRun(userText: String, assistantText: String): Boolean {
        val user = userText.trim()
        val assistant = assistantText.trim()
        if (user.isEmpty() || assistant.isEmpty()) return false
        if (isTechnicalUtterance(user) || isTechnicalUtterance(assistant)) return false
        return true
    }

    fun isLocalStub(llm: LlmProvider): Boolean {
        val id = llm.id.lowercase()
        return id.equals(LOCAL_STUB_ID, ignoreCase = true) ||
            id.startsWith("on-device") ||
            (id.startsWith("execution-router") && id.contains("local_only"))
    }

    fun parseOpsJson(raw: String): List<FactOp> {
        val cleaned = stripCodeFence(raw).trim()
        if (cleaned.isEmpty()) return emptyList()
        return runCatching {
            val envelope = json.decodeFromString<FactOpsEnvelope>(cleaned)
            envelope.ops.orEmpty().mapNotNull { normalizeOp(it) }
        }.recoverCatching {
            // Accept a bare JSON array.
            json.decodeFromString<List<FactOpDto>>(cleaned).mapNotNull { normalizeOp(it) }
        }.getOrElse {
            VoxDebugLog.w(TAG, "Memory: auto-extract parse error: ${it.message}")
            emptyList()
        }
    }

    fun applyOps(ops: List<FactOp>): Int {
        var applied = 0
        val ts = nowMs()
        for (op in ops) {
            when (op) {
                is FactOp.Add -> {
                    val text = op.text.trim()
                    if (text.isEmpty() || looksTransient(text)) continue
                    memory.addFact(
                        text = text,
                        createdAt = ts,
                        category = op.category,
                        source = MemoryFactSource.AUTO,
                    )
                    VoxDebugLog.i(TAG, "Memory: auto-extract add")
                    applied++
                }
                is FactOp.Update -> {
                    val text = op.text.trim()
                    if (text.isEmpty() || looksTransient(text)) continue
                    val updated = memory.updateFactById(
                        id = op.id,
                        text = text,
                        category = op.category,
                        // Keep existing source (MANUAL stays MANUAL).
                        nowMs = ts,
                    )
                    if (updated != null) {
                        VoxDebugLog.i(TAG, "Memory: auto-extract update")
                        applied++
                    }
                }
                is FactOp.Delete -> {
                    if (memory.deleteFactById(op.id)) {
                        VoxDebugLog.i(TAG, "Memory: auto-extract delete")
                        applied++
                    }
                }
            }
        }
        return applied
    }

    private suspend fun requestOps(
        llm: LlmProvider,
        userText: String,
        assistantText: String,
        snapshot: List<MemoryFactRef>,
    ): List<FactOp> {
        val factsBlock = if (snapshot.isEmpty()) {
            "(нет)"
        } else {
            snapshot.joinToString("\n") { "- id=${it.id} | ${it.text}" }
        }
        val userPayload = buildString {
            appendLine("Текущие факты:")
            appendLine(factsBlock)
            appendLine()
            appendLine("Реплика пользователя:")
            appendLine(userText)
            appendLine()
            appendLine("Реплика ассистента:")
            appendLine(assistantText)
        }
        val result = llm.complete(
            LlmRequest(
                messages = listOf(
                    ChatMessage(role = "system", content = SYSTEM_PROMPT),
                    ChatMessage(role = "user", content = userPayload),
                ),
                tools = emptyList(),
                toolChoice = null,
            ),
        )
        return when (result) {
            is LlmResult.Success -> {
                val content = result.response.message.content
                    ?: result.response.rawContent
                    ?: ""
                parseOpsJson(content)
            }
            is LlmResult.Failure -> {
                VoxDebugLog.w(TAG, "Memory: auto-extract llm error: ${result.message}")
                emptyList()
            }
        }
    }

    private fun normalizeOp(dto: FactOpDto): FactOp? {
        val type = dto.op?.trim()?.lowercase().orEmpty()
        return when (type) {
            "add" -> {
                val text = dto.text?.trim().orEmpty()
                if (text.isEmpty() || looksTransient(text)) return null
                FactOp.Add(text = text, category = parseCategory(dto.category))
            }
            "update" -> {
                val id = dto.id?.trim().orEmpty()
                val text = dto.text?.trim().orEmpty()
                if (id.isEmpty() || text.isEmpty() || looksTransient(text)) return null
                FactOp.Update(id = id, text = text, category = parseCategory(dto.category))
            }
            "delete" -> {
                val id = dto.id?.trim().orEmpty()
                if (id.isEmpty()) return null
                FactOp.Delete(id = id)
            }
            else -> null
        }
    }

    companion object {
        private const val TAG = "Memory"
        const val LOCAL_STUB_ID = "local-stub"

        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

        val SYSTEM_PROMPT: String = """
            Ты извлекаешь долгосрочные факты о пользователе из одной пары реплик диалога.
            Верни СТРОГО JSON без пояснений в одном из форматов:
            {"ops":[{"op":"add","text":"...","category":"PREFERENCES"}]}
            или {"ops":[]} если сохранять нечего.
            Допустимые op: add (text, category), update (id, text, category), delete (id).
            category: PEOPLE | PREFERENCES | HABITS | OTHER.

            Сохраняй ТОЛЬКО устойчивые факты: близкие и роли («жена Надя»), предпочтения,
            привычки, важные чаты/адреса/приложения.
            НЕ сохраняй разовые команды, таймеры, погоду, текущее время, текст отправленных
            сообщений, временные статусы («сейчас открываю…»).
            Если похожий факт уже есть в списке — делай update по его id, не создавай дубликат.
            Если новой долгосрочной информации нет — верни пустой список ops.
        """.trimIndent()

        fun isTechnicalUtterance(text: String): Boolean {
            val t = text.trim()
            if (t.isEmpty()) return true
            if (t.startsWith("Ошибка:", ignoreCase = true)) return true
            if (t.equals("Готово.", ignoreCase = true)) return true
            if (t.startsWith("[") && t.endsWith("]")) return true
            return false
        }

        fun looksTransient(text: String): Boolean {
            val t = text.lowercase()
            val needles = listOf(
                "погод",
                "таймер",
                "будильник",
                "текущее время",
                "который час",
                "отправь сообщен",
                "отправь в telegram",
                "открой ",
                "сейчас открыв",
                "поставь таймер",
                "заведи таймер",
            )
            return needles.any { t.contains(it) }
        }

        fun parseCategory(raw: String?): MemoryFactCategory {
            val value = raw?.trim()?.uppercase().orEmpty()
            return runCatching { MemoryFactCategory.valueOf(value) }
                .getOrDefault(MemoryFactCategory.OTHER)
        }

        fun stripCodeFence(raw: String): String {
            val trimmed = raw.trim()
            if (!trimmed.startsWith("```")) return trimmed
            return trimmed
                .removePrefix("```json")
                .removePrefix("```JSON")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
        }
    }
}

sealed class FactOp {
    data class Add(val text: String, val category: MemoryFactCategory) : FactOp()
    data class Update(
        val id: String,
        val text: String,
        val category: MemoryFactCategory,
    ) : FactOp()
    data class Delete(val id: String) : FactOp()
}

sealed class ExtractOutcome {
    data object Skipped : ExtractOutcome()
    data class Applied(val count: Int) : ExtractOutcome()
}

@Serializable
private data class FactOpsEnvelope(
    val ops: List<FactOpDto>? = null,
)

@Serializable
private data class FactOpDto(
    val op: String? = null,
    val id: String? = null,
    val text: String? = null,
    val category: String? = null,
)
