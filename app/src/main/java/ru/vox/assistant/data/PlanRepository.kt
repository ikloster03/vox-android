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
 *
 * Mutations commit under [lock] (stage → fsync → atomic replace → backup refresh)
 * and publish to [tasks] only after the commit succeeds.
 */
class PlanRepository(
    private val file: File,
    private val fs: PlanFileSystem = RealPlanFileSystem,
) {
    constructor(context: Context) : this(File(context.filesDir, FILE_NAME))

    private val lock = ReentrantLock()
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    private val backupFile = File(file.parentFile, BACKUP_NAME)
    private val stagingFile = File(file.parentFile, STAGING_NAME)

    private val _tasks = MutableStateFlow<List<PlanTask>>(emptyList())
    val tasks: StateFlow<List<PlanTask>> = _tasks.asStateFlow()

    private val _loadHealth = MutableStateFlow<PlanLoadHealth>(PlanLoadHealth.Ok)
    val loadHealth: StateFlow<PlanLoadHealth> = _loadHealth.asStateFlow()

    /** When true, the next successful commit quarantines damaged primary/backup first. */
    @Volatile
    private var quarantineBeforeNextWrite: Boolean = false

    /** Backup is one generation behind and must be refreshed or deleted before the next commit. */
    @Volatile
    private var staleBackupNeedsCleanup: Boolean = false

    init {
        lock.withLock {
            bootstrapLocked()
        }
    }

    private fun bootstrapLocked() {
        clearLeftoverStagingLocked()
        when (val loaded = loadSnapshotLocked()) {
            is LoadOutcome.FirstRun -> {
                quarantineBeforeNextWrite = false
                _loadHealth.value = PlanLoadHealth.Ok
                _tasks.value = emptyList()
            }
            is LoadOutcome.Ready -> {
                quarantineBeforeNextWrite = false
                val recovered = recoverOrphanedInProgress(loaded.tasks)
                val needsCommit = loaded.fromBackup || recovered !== loaded.tasks
                if (needsCommit) {
                    when (val commit = commitLocked(recovered)) {
                        is CommitOutcome.Success -> {
                            _loadHealth.value = if (loaded.fromBackup) {
                                PlanLoadHealth.RestoredFromBackup
                            } else {
                                PlanLoadHealth.Ok
                            }
                            _tasks.value = recovered
                        }
                        is CommitOutcome.Failed -> {
                            // Disk unchanged. Publish the loaded snapshot only (already committed
                            // bytes from primary or backup) — never the unsaved PAUSED rewrite.
                            _loadHealth.value = if (loaded.fromBackup) {
                                PlanLoadHealth.RestoredFromBackup
                            } else {
                                PlanLoadHealth.Ok
                            }
                            _tasks.value = loaded.tasks
                            VoxDebugLog.e(
                                TAG,
                                "startup commit failed kind=${commit.kind} fromBackup=${loaded.fromBackup}",
                            )
                        }
                    }
                } else {
                    _loadHealth.value = PlanLoadHealth.Ok
                    _tasks.value = loaded.tasks
                    if (!loaded.fromBackup) {
                        syncBackupWithPrimaryLocked()
                    }
                }
            }
            is LoadOutcome.IoError -> {
                quarantineBeforeNextWrite = false
                _loadHealth.value = PlanLoadHealth.IoError(loaded.kind)
                // Keep any previously published snapshot; never treat this as an empty plan.
                if (_tasks.value.isEmpty()) {
                    _tasks.value = emptyList()
                }
                VoxDebugLog.e(TAG, "plan load io error kind=${loaded.kind}")
            }
            is LoadOutcome.Unrecoverable -> {
                quarantineBeforeNextWrite = true
                _loadHealth.value = PlanLoadHealth.Unrecoverable
                _tasks.value = emptyList()
                VoxDebugLog.e(TAG, "plan load unrecoverable; files left untouched")
            }
        }
    }

    /**
     * After a process death, leftover [PlanTaskStatus.IN_PROGRESS] rows would stay
     * forever «Активна» with no live tracker. Rewrite them to [PlanTaskStatus.PAUSED].
     * Does not persist by itself — caller commits when the list actually changes.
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
            val recovered = out.count {
                it.status == PlanTaskStatus.PAUSED &&
                    it.lastCompletedStep?.contains(note) == true
            }
            VoxDebugLog.i(TAG, "recovered $recovered orphaned IN_PROGRESS → PAUSED")
        }
        return if (changed) out else tasks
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
        unconfirmedTelegramSends: List<UnconfirmedTelegramSend> = emptyList(),
        nowMs: Long = System.currentTimeMillis(),
    ): PlanMutationResult<PlanTask> {
        val task = PlanTask(
            id = UUID.randomUUID().toString(),
            title = title.trim().ifBlank { deriveTitle(details) },
            details = details.trim(),
            status = status,
            lastCompletedStep = lastCompletedStep,
            scheduledNote = scheduledNote?.trim()?.ifBlank { null },
            unconfirmedTelegramSends = unconfirmedTelegramSends,
            createdAt = nowMs,
            updatedAt = nowMs,
        )
        return lock.withLock {
            blockedByUnreadableStoreLocked()?.let { return@withLock it }
            val next = _tasks.value + task
            when (val commit = commitLocked(next)) {
                is CommitOutcome.Success -> {
                    _tasks.value = next
                    VoxDebugLog.i(TAG, "add id=${task.id} status=${task.status}")
                    PlanMutationResult.Ok(task)
                }
                is CommitOutcome.Failed -> {
                    VoxDebugLog.e(TAG, "add persist failed id=${task.id} kind=${commit.kind}")
                    PlanMutationResult.PersistFailed(commit.kind)
                }
            }
        }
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
    ): PlanMutationResult<PlanTask> {
        return lock.withLock {
            blockedByUnreadableStoreLocked()?.let { return@withLock it }
            val index = findIndexLocked(idOrTitle) ?: return@withLock PlanMutationResult.NotFound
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
            when (val commit = commitLocked(next)) {
                is CommitOutcome.Success -> {
                    _tasks.value = next
                    VoxDebugLog.i(TAG, "edit id=${updated.id} status=${updated.status}")
                    PlanMutationResult.Ok(updated)
                }
                is CommitOutcome.Failed -> {
                    VoxDebugLog.e(TAG, "edit persist failed id=${updated.id} kind=${commit.kind}")
                    PlanMutationResult.PersistFailed(commit.kind)
                }
            }
        }
    }

    fun delete(idOrTitle: String): PlanMutationResult<Unit> {
        return lock.withLock {
            blockedByUnreadableStoreLocked()?.let { return@withLock it }
            val index = findIndexLocked(idOrTitle) ?: return@withLock PlanMutationResult.NotFound
            val removed = _tasks.value[index]
            val next = _tasks.value.toMutableList().also { it.removeAt(index) }
            when (val commit = commitLocked(next)) {
                is CommitOutcome.Success -> {
                    _tasks.value = next
                    VoxDebugLog.i(TAG, "delete id=${removed.id}")
                    PlanMutationResult.Ok(Unit)
                }
                is CommitOutcome.Failed -> {
                    VoxDebugLog.e(TAG, "delete persist failed id=${removed.id} kind=${commit.kind}")
                    PlanMutationResult.PersistFailed(commit.kind)
                }
            }
        }
    }

    fun find(idOrTitle: String): PlanTask? = lock.withLock {
        if (blockedByUnreadableStoreLocked() != null) return@withLock null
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
        unconfirmedTelegramSends: List<UnconfirmedTelegramSend>? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): PlanMutationResult<PlanTask> {
        if (!existingTaskId.isNullOrBlank()) {
            when (
                val edited = edit(
                    idOrTitle = existingTaskId,
                    status = PlanTaskStatus.PAUSED,
                    lastCompletedStep = lastCompletedStep,
                    unconfirmedTelegramSends = unconfirmedTelegramSends,
                    nowMs = nowMs,
                )
            ) {
                is PlanMutationResult.Ok -> return edited
                is PlanMutationResult.PersistFailed -> return edited
                // A deleted or never-saved id must not fall through and re-add the row.
                PlanMutationResult.NotFound -> return PlanMutationResult.NotFound
            }
        }
        val existing = lock.withLock {
            if (blockedByUnreadableStoreLocked() != null) {
                return@withLock null
            }
            _tasks.value.firstOrNull {
                it.status == PlanTaskStatus.IN_PROGRESS &&
                    it.details.equals(instruction.trim(), ignoreCase = true)
            }
        }
        if (_loadHealth.value is PlanLoadHealth.IoError) {
            return PlanMutationResult.PersistFailed(
                (_loadHealth.value as PlanLoadHealth.IoError).kind,
            )
        }
        if (existing != null) {
            return edit(
                idOrTitle = existing.id,
                status = PlanTaskStatus.PAUSED,
                lastCompletedStep = lastCompletedStep,
                unconfirmedTelegramSends = unconfirmedTelegramSends,
                nowMs = nowMs,
            )
        }
        return add(
            title = title ?: deriveTitle(instruction),
            details = instruction,
            status = PlanTaskStatus.PAUSED,
            lastCompletedStep = lastCompletedStep,
            unconfirmedTelegramSends = unconfirmedTelegramSends.orEmpty(),
            nowMs = nowMs,
        )
    }

    fun markInProgress(
        idOrTitle: String,
        unconfirmedTelegramSends: List<UnconfirmedTelegramSend>? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): PlanMutationResult<PlanTask> =
        edit(
            idOrTitle = idOrTitle,
            status = PlanTaskStatus.IN_PROGRESS,
            unconfirmedTelegramSends = unconfirmedTelegramSends,
            nowMs = nowMs,
        )

    /** Retry a startup [PlanLoadHealth.IoError] without requiring a mutation. */
    fun retryLoadIfIoError() {
        lock.withLock {
            if (_loadHealth.value is PlanLoadHealth.IoError) {
                bootstrapLocked()
            }
        }
    }

    fun markCompleted(idOrTitle: String, nowMs: Long = System.currentTimeMillis()): PlanMutationResult<PlanTask> =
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
    ): PlanMutationResult<PlanTask> =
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
    ): PlanMutationResult<PlanTask> =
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

    private sealed class LoadOutcome {
        data object FirstRun : LoadOutcome()
        data class Ready(val tasks: List<PlanTask>, val fromBackup: Boolean) : LoadOutcome()
        data class IoError(val kind: String) : LoadOutcome()
        data object Unrecoverable : LoadOutcome()
    }

    private sealed class CommitOutcome {
        data object Success : CommitOutcome()
        data class Failed(val kind: String) : CommitOutcome()
    }

    private sealed class FileRead {
        data class Text(val content: String) : FileRead()
        data object Missing : FileRead()
        data class Corrupt(val kind: String) : FileRead()
        data class IoError(val kind: String) : FileRead()
    }

    private fun readPlanFile(target: File): FileRead {
        if (!fs.exists(target)) return FileRead.Missing
        val raw = try {
            fs.readUtf8(target)
        } catch (t: Throwable) {
            return FileRead.IoError(t.javaClass.simpleName)
        }
        return try {
            json.decodeFromString<List<PlanTask>>(raw)
            FileRead.Text(raw)
        } catch (t: Throwable) {
            // Decode errors must not log t.message — kotlinx.serialization may quote JSON.
            FileRead.Corrupt(t.javaClass.simpleName)
        }
    }

    private fun decodeTasks(raw: String): List<PlanTask> =
        json.decodeFromString(raw)

    private fun loadSnapshotLocked(): LoadOutcome {
        val primary = readPlanFile(file)
        when (primary) {
            is FileRead.Text -> {
                return LoadOutcome.Ready(decodeTasks(primary.content), fromBackup = false)
            }
            is FileRead.IoError -> {
                return LoadOutcome.IoError(primary.kind)
            }
            FileRead.Missing, is FileRead.Corrupt -> Unit
        }

        val backup = readPlanFile(backupFile)
        when (backup) {
            is FileRead.Text -> {
                VoxDebugLog.w(
                    TAG,
                    "primary unusable (${primary::class.simpleName}); restoring backup",
                )
                return LoadOutcome.Ready(decodeTasks(backup.content), fromBackup = true)
            }
            is FileRead.IoError -> {
                // Primary missing or corrupt and backup unread: the backup may be healthy.
                return LoadOutcome.IoError(backup.kind)
            }
            FileRead.Missing, is FileRead.Corrupt -> Unit
        }

        if (primary is FileRead.Missing && backup is FileRead.Missing) {
            return LoadOutcome.FirstRun
        }
        return LoadOutcome.Unrecoverable
    }

    private fun clearLeftoverStagingLocked() {
        if (fs.exists(stagingFile)) {
            fs.deleteIfExists(stagingFile)
            VoxDebugLog.i(TAG, "cleared leftover staging file")
        }
    }

    /** @return false when a damaged file could not be moved aside. */
    private fun quarantineDamagedLocked(nowMs: Long = System.currentTimeMillis()): Boolean {
        fun moveAside(target: File): Boolean {
            if (!fs.exists(target)) return true
            val dest = File(target.parentFile, "${target.name}.corrupt.$nowMs")
            return try {
                fs.atomicMove(target, dest)
                VoxDebugLog.w(TAG, "quarantined ${target.name}")
                true
            } catch (t: Throwable) {
                VoxDebugLog.e(
                    TAG,
                    "quarantine failed name=${target.name} kind=${t.javaClass.simpleName}",
                )
                false
            }
        }
        if (!moveAside(file)) return false
        if (!moveAside(backupFile)) return false
        return true
    }

    /**
     * Under IoError, retry the load before any mutation or lookup.
     * @return PersistFailed when the store is still unreadable; null when the caller may proceed.
     */
    private fun blockedByUnreadableStoreLocked(): PlanMutationResult<Nothing>? {
        if (_loadHealth.value !is PlanLoadHealth.IoError) return null
        bootstrapLocked()
        val health = _loadHealth.value
        return if (health is PlanLoadHealth.IoError) {
            PlanMutationResult.PersistFailed(health.kind)
        } else {
            null
        }
    }

    /**
     * Stage → fsync → replace primary → refresh backup to the same bytes → done.
     * Does not publish [StateFlow].
     */
    private fun commitLocked(tasks: List<PlanTask>): CommitOutcome {
        val payload = try {
            json.encodeToString(tasks)
        } catch (t: Throwable) {
            return CommitOutcome.Failed(t.javaClass.simpleName)
        }
        if (staleBackupNeedsCleanup) {
            cleanupStaleBackupLocked()
            if (staleBackupNeedsCleanup) {
                return CommitOutcome.Failed("StaleBackup")
            }
        }
        if (quarantineBeforeNextWrite) {
            if (!quarantineDamagedLocked()) {
                return CommitOutcome.Failed("QuarantineFailed")
            }
            quarantineBeforeNextWrite = false
        }
        clearLeftoverStagingLocked()
        return try {
            fs.writeUtf8Sync(stagingFile, payload)
            fs.atomicMove(stagingFile, file)
            refreshBackupLocked(payload)
            if (_loadHealth.value !is PlanLoadHealth.Ok &&
                _loadHealth.value !is PlanLoadHealth.RestoredFromBackup
            ) {
                _loadHealth.value = PlanLoadHealth.Ok
            }
            CommitOutcome.Success
        } catch (t: Throwable) {
            fs.deleteIfExists(stagingFile)
            // Never log t.message — may quote path or payload fragments.
            CommitOutcome.Failed(t.javaClass.simpleName)
        }
    }

    /**
     * When primary is the source of truth, make backup match it.
     * Best-effort: visible tasks and load health stay unchanged.
     */
    private fun syncBackupWithPrimaryLocked() {
        val primary = try {
            if (!fs.exists(file)) return
            fs.readUtf8(file)
        } catch (t: Throwable) {
            VoxDebugLog.e(TAG, "backup sync primary read failed kind=${t.javaClass.simpleName}")
            return
        }
        val backupMatches = try {
            fs.exists(backupFile) && fs.readUtf8(backupFile) == primary
        } catch (t: Throwable) {
            VoxDebugLog.e(TAG, "backup sync read failed kind=${t.javaClass.simpleName}")
            false
        }
        if (backupMatches) return
        refreshBackupLocked(primary)
    }

    private fun refreshBackupLocked(payload: String) {
        val backupStaging = File(file.parentFile, "$BACKUP_NAME.staging")
        try {
            fs.deleteIfExists(backupStaging)
            fs.writeUtf8Sync(backupStaging, payload)
            fs.atomicMove(backupStaging, backupFile)
            staleBackupNeedsCleanup = false
        } catch (t: Throwable) {
            fs.deleteIfExists(backupStaging)
            VoxDebugLog.e(TAG, "backup refresh failed kind=${t.javaClass.simpleName}")
            val removed = try {
                fs.deleteIfExists(backupFile) && !fs.exists(backupFile)
            } catch (deleteError: Throwable) {
                VoxDebugLog.e(
                    TAG,
                    "stale backup delete failed kind=${deleteError.javaClass.simpleName}",
                )
                false
            }
            staleBackupNeedsCleanup = !removed
        }
    }

    private fun cleanupStaleBackupLocked() {
        val removed = try {
            fs.deleteIfExists(backupFile) && !fs.exists(backupFile)
        } catch (t: Throwable) {
            VoxDebugLog.e(TAG, "stale backup retry failed kind=${t.javaClass.simpleName}")
            false
        }
        if (removed) staleBackupNeedsCleanup = false
    }

    private fun deriveTitle(details: String): String {
        val clean = details.trim().replace(Regex("""\s+"""), " ")
        return if (clean.length <= 48) clean.ifBlank { "Задача" } else clean.take(48).trimEnd()
    }

    companion object {
        private const val TAG = "Plan"
        const val FILE_NAME = "plan_tasks.json"
        const val BACKUP_NAME = "plan_tasks.json.bak"
        const val STAGING_NAME = "plan_tasks.json.staging"
        const val ORPHAN_RESTART_NOTE =
            "Прервано: приложение перезапустилось (сбой или закрытие процесса)"
    }
}
