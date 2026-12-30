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
import ru.vox.core.debug.VoxDebugLog

@Serializable
enum class PlanTaskStatus {
    PLANNED,
    IN_PROGRESS,
    PAUSED,
    COMPLETED,
    CANCELLED,
}

/**
 * Unconfirmed Telegram send held across Plan pause / process restart.
 * [textNorm] is required for matching and must never be written to logs or
 * self-check / list-tool output.
 */
@Serializable
data class UnconfirmedTelegramSend(
    val chatNorm: String,
    val textNorm: String,
    /** Transcript match count before the unconfirmed Send click. */
    val beforeMessageCount: Int = 0,
    /** Epoch ms when that Send was attempted (for timestamp correlation). */
    val sendStartedAtEpochMs: Long = 0L,
)

@Serializable
data class PlanTask(
    val id: String,
    val title: String,
    val details: String,
    val status: PlanTaskStatus = PlanTaskStatus.PLANNED,
    val lastCompletedStep: String? = null,
    val scheduledNote: String? = null,
    val unconfirmedTelegramSends: List<UnconfirmedTelegramSend> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

/**
 * Persistent plan / paused-task store. Thread-safe JSON file under app filesDir.
 */
class PlanRepository(
    private val file: File,
) {
    constructor(context: Context) : this(File(context.filesDir, FILE_NAME))

    private val lock = ReentrantLock()
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    private val _tasks = MutableStateFlow<List<PlanTask>>(emptyList())
    val tasks: StateFlow<List<PlanTask>> = _tasks.asStateFlow()

    init {
        lock.withLock {
            _tasks.value = recoverOrphanedInProgress(load())
        }
    }

    /**
     * After a process death, leftover [PlanTaskStatus.IN_PROGRESS] rows would stay
     * forever «Активна» with no live tracker. Rewrite them to [PlanTaskStatus.PAUSED].
     */
    internal fun recoverOrphanedInProgress(
        tasks: List<PlanTask>,
        nowMs: Long = System.currentTimeMillis(),
        note: String = ORPHAN_RESTART_NOTE,
    ): List<PlanTask> {
        var changed = false
        val out = tasks.map { task ->
            if (task.status != PlanTaskStatus.IN_PROGRESS) {
                task
            } else {
                changed = true
                val step = when {
                    task.lastCompletedStep.isNullOrBlank() -> note
                    task.lastCompletedStep.contains(note) -> task.lastCompletedStep
                    else -> "${task.lastCompletedStep} · $note"
                }
                task.copy(
                    status = PlanTaskStatus.PAUSED,
                    lastCompletedStep = step,
                    updatedAt = nowMs,
                )
            }
        }
        if (changed) {
            persist(out)
            val recovered = out.count {
                it.status == PlanTaskStatus.PAUSED &&
                    it.lastCompletedStep?.contains(note) == true
            }
            VoxDebugLog.i(TAG, "recovered $recovered orphaned IN_PROGRESS → PAUSED")
        }
        return out
    }

    fun list(): List<PlanTask> = _tasks.value

    fun activeOrPausedCount(): Int =
        _tasks.value.count {
            it.status == PlanTaskStatus.PAUSED || it.status == PlanTaskStatus.IN_PROGRESS
        }

    fun add(
        title: String,
        details: String,
        scheduledNote: String? = null,
        status: PlanTaskStatus = PlanTaskStatus.PLANNED,
        lastCompletedStep: String? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): PlanTask {
        val task = PlanTask(
            id = UUID.randomUUID().toString(),
            title = title.trim().ifBlank { deriveTitle(details) },
            details = details.trim(),
            status = status,
            lastCompletedStep = lastCompletedStep,
            scheduledNote = scheduledNote?.trim()?.ifBlank { null },
            createdAt = nowMs,
            updatedAt = nowMs,
        )
        lock.withLock {
            val next = _tasks.value + task
            _tasks.value = next
            persist(next)
        }
        VoxDebugLog.i(TAG, "add id=${task.id} status=${task.status} title=${task.title}")
        return task
    }

    fun edit(
        idOrTitle: String,
        title: String? = null,
        details: String? = null,
        scheduledNote: String? = null,
        status: PlanTaskStatus? = null,
        lastCompletedStep: String? = null,
        clearLastStep: Boolean = false,
        unconfirmedTelegramSends: List<UnconfirmedTelegramSend>? = null,
        clearUnconfirmedTelegramSends: Boolean = false,
        nowMs: Long = System.currentTimeMillis(),
    ): PlanTask? {
        return lock.withLock {
            val index = findIndexLocked(idOrTitle) ?: return@withLock null
            val current = _tasks.value[index]
            val updated = current.copy(
                title = title?.trim()?.takeIf { it.isNotEmpty() } ?: current.title,
                details = details?.trim()?.takeIf { it.isNotEmpty() } ?: current.details,
                scheduledNote = when {
                    scheduledNote == null -> current.scheduledNote
                    scheduledNote.isBlank() -> null
                    else -> scheduledNote.trim()
                },
                status = status ?: current.status,
                lastCompletedStep = when {
                    clearLastStep -> null
                    lastCompletedStep != null -> lastCompletedStep
                    else -> current.lastCompletedStep
                },
                unconfirmedTelegramSends = when {
                    clearUnconfirmedTelegramSends -> emptyList()
                    unconfirmedTelegramSends != null -> unconfirmedTelegramSends
                    else -> current.unconfirmedTelegramSends
                },
                updatedAt = nowMs,
            )
            val next = _tasks.value.toMutableList().also { it[index] = updated }
            _tasks.value = next
            persist(next)
            VoxDebugLog.i(TAG, "edit id=${updated.id} status=${updated.status}")
            updated
        }
    }

    fun delete(idOrTitle: String): Boolean {
        return lock.withLock {
            val index = findIndexLocked(idOrTitle) ?: return@withLock false
            val removed = _tasks.value[index]
            val next = _tasks.value.toMutableList().also { it.removeAt(index) }
            _tasks.value = next
            persist(next)
            VoxDebugLog.i(TAG, "delete id=${removed.id} title=${removed.title}")
            true
        }
    }

    fun find(idOrTitle: String): PlanTask? = lock.withLock {
        findIndexLocked(idOrTitle)?.let { _tasks.value[it] }
    }

    fun latestPaused(): PlanTask? =
        _tasks.value
            .filter { it.status == PlanTaskStatus.PAUSED }
            .maxByOrNull { it.updatedAt }

    fun savePausedFromRun(
        instruction: String,
        title: String?,
        lastCompletedStep: String?,
        existingTaskId: String? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): PlanTask {
        if (!existingTaskId.isNullOrBlank()) {
            edit(
                idOrTitle = existingTaskId,
                status = PlanTaskStatus.PAUSED,
                lastCompletedStep = lastCompletedStep,
                nowMs = nowMs,
            )?.let { return it }
        }
        val existing = _tasks.value.firstOrNull {
            it.status == PlanTaskStatus.IN_PROGRESS &&
                it.details.equals(instruction.trim(), ignoreCase = true)
        }
        if (existing != null) {
            return edit(
                idOrTitle = existing.id,
                status = PlanTaskStatus.PAUSED,
                lastCompletedStep = lastCompletedStep,
                nowMs = nowMs,
            )!!
        }
        return add(
            title = title ?: deriveTitle(instruction),
            details = instruction,
            status = PlanTaskStatus.PAUSED,
            lastCompletedStep = lastCompletedStep,
            nowMs = nowMs,
        )
    }

    fun markInProgress(idOrTitle: String, nowMs: Long = System.currentTimeMillis()): PlanTask? =
        edit(idOrTitle = idOrTitle, status = PlanTaskStatus.IN_PROGRESS, nowMs = nowMs)

    fun markCompleted(idOrTitle: String, nowMs: Long = System.currentTimeMillis()): PlanTask? =
        edit(
            idOrTitle = idOrTitle,
            status = PlanTaskStatus.COMPLETED,
            clearUnconfirmedTelegramSends = true,
            nowMs = nowMs,
        )

    fun markCancelled(
        idOrTitle: String,
        lastCompletedStep: String? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): PlanTask? =
        edit(
            idOrTitle = idOrTitle,
            status = PlanTaskStatus.CANCELLED,
            lastCompletedStep = lastCompletedStep,
            clearUnconfirmedTelegramSends = true,
            nowMs = nowMs,
        )

    fun setUnconfirmedTelegramSends(
        idOrTitle: String,
        sends: List<UnconfirmedTelegramSend>,
        nowMs: Long = System.currentTimeMillis(),
    ): PlanTask? =
        edit(idOrTitle = idOrTitle, unconfirmedTelegramSends = sends, nowMs = nowMs)

    fun formatListForTool(): String {
        val items = _tasks.value.filter {
            it.status == PlanTaskStatus.PLANNED ||
                it.status == PlanTaskStatus.PAUSED ||
                it.status == PlanTaskStatus.IN_PROGRESS
        }
        if (items.isEmpty()) return "В плане нет будущих или запаузенных задач."
        return items.joinToString(separator = "\n") { task ->
            val step = task.lastCompletedStep?.let { " · последний шаг: $it" }.orEmpty()
            val note = task.scheduledNote?.let { " · заметка: $it" }.orEmpty()
            "- [${task.status}] ${task.title}: ${task.details}$step$note (id=${task.id})"
        }
    }

    private fun findIndexLocked(idOrTitle: String): Int? {
        val needle = idOrTitle.trim()
        if (needle.isEmpty()) return null
        val byId = _tasks.value.indexOfFirst { it.id == needle }
        if (byId >= 0) return byId
        val byTitle = _tasks.value.indexOfFirst { it.title.equals(needle, ignoreCase = true) }
        if (byTitle >= 0) return byTitle
        val byContains = _tasks.value.indexOfFirst {
            it.title.contains(needle, ignoreCase = true) ||
                it.details.contains(needle, ignoreCase = true)
        }
        return byContains.takeIf { it >= 0 }
    }

    private fun load(): List<PlanTask> {
        if (!file.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<List<PlanTask>>(file.readText())
        }.getOrElse {
            VoxDebugLog.w(TAG, "failed to load plan: ${it.message}")
            emptyList()
        }
    }

    private fun persist(tasks: List<PlanTask>) {
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(json.encodeToString(tasks))
        }.onFailure {
            VoxDebugLog.e(TAG, "failed to persist plan: ${it.message}")
        }
    }

    private fun deriveTitle(details: String): String {
        val clean = details.trim().replace(Regex("""\s+"""), " ")
        return if (clean.length <= 48) clean.ifBlank { "Задача" } else clean.take(48).trimEnd()
    }

    companion object {
        private const val TAG = "Plan"
        const val FILE_NAME = "plan_tasks.json"
        const val ORPHAN_RESTART_NOTE =
            "Прервано: приложение перезапустилось (сбой или закрытие процесса)"
    }
}
