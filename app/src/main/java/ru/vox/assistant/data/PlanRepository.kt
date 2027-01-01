package ru.vox.assistant.data

import android.content.Context
import java.io.File
import java.util.UUID
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ru.vox.core.data.storage.StorageDispatchers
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
@Suppress("LargeClass") // Dual sync/async until roadmap 11 owns session scopes.
class PlanRepository(
    private val file: File,
    private val fs: PlanFileSystem = RealPlanFileSystem,
    private val storageDispatchers: StorageDispatchers = StorageDispatchers(),
) {
    constructor(
        context: Context,
        storageDispatchers: StorageDispatchers = StorageDispatchers(),
    ) : this(File(context.filesDir, FILE_NAME), storageDispatchers = storageDispatchers)

    private val lock = ReentrantLock()
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    private val backupFile = File(file.parentFile, BACKUP_NAME)

    // Exists across process death between primary replacement and backup refresh.
    private val backupFence = File(file.parentFile, "$FILE_NAME.backup-pending")
    private val stagingFile = File(file.parentFile, STAGING_NAME)

    private val _tasks = MutableStateFlow<List<PlanTask>>(emptyList())
    val tasks: StateFlow<List<PlanTask>> = _tasks.asStateFlow()

    private val _loadHealth = MutableStateFlow<PlanLoadHealth>(PlanLoadHealth.Loading)
    val loadHealth: StateFlow<PlanLoadHealth> = _loadHealth.asStateFlow()

    /** When true, the next successful commit quarantines damaged primary/backup first. */
    @Volatile
    private var quarantineBeforeNextWrite: Boolean = false

    /** Backup is one generation behind and must be refreshed or deleted before the next commit. */
    @Volatile
    private var staleBackupNeedsCleanup: Boolean = false

    /** A first mutation may have completed startup before the deferred loader runs. */
    suspend fun load() = onDiskAsync { ensureBootstrappedLocked() }

    private class Callback(val owner: PlanRepository) : AbstractCoroutineContextElement(Key) {
        companion object Key : CoroutineContext.Key<Callback>
    }

    private val callbackLock = Any()

    @Volatile
    private var lastCallback: Job? = null

    /** Register before dispatch so a quick resume cannot overtake the queued pause. */
    internal fun persistFromCallback(scope: CoroutineScope, block: suspend () -> Unit): Job {
        val job = synchronized(callbackLock) {
            val previous = lastCallback
            scope.launch(Callback(this), start = CoroutineStart.LAZY) {
                previous?.join()
                block()
            }.also { lastCallback = it }
        }
        job.start()
        return job
    }

    private suspend fun <T> onDiskAsync(block: () -> T): T {
        // A callback already waits for its predecessor. Never join itself or its successor.
        if (coroutineContext[Callback]?.owner !== this) lastCallback?.join()
        return storageDispatchers.onIoSerialized { lock.withLock(block) }
    }

    /**
     * Test / legacy sync facade over suspend Plan APIs. Production overlay
     * stop/pause/cancel must schedule durable writes on applicationScope
     * instead of calling these from the main thread.
     */
    private fun <T> syncBridge(api: String, block: suspend () -> T): T {
        storageDispatchers.warnIfMain(api)
        return runBlocking { block() }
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
                    when (val commit = commitLocked(recovered, restoring = loaded.fromBackup)) {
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

    /** @see PlanOrphanRecovery.recoverOrphanedInProgress */
    internal fun recoverOrphanedInProgress(
        tasks: List<PlanTask>,
        nowMs: Long = System.currentTimeMillis(),
        note: String = ORPHAN_RESTART_NOTE,
    ): List<PlanTask> = PlanOrphanRecovery.recoverOrphanedInProgress(tasks, nowMs, note)

    fun list(): List<PlanTask> = _tasks.value

    fun activeOrPausedCount(): Int = _tasks.value.count {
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
    ): PlanMutationResult<PlanTask> = syncBridge("PlanRepository.add") {
        addAsync(
            title = title,
            details = details,
            scheduledNote = scheduledNote,
            status = status,
            lastCompletedStep = lastCompletedStep,
            unconfirmedTelegramSends = unconfirmedTelegramSends,
            nowMs = nowMs,
        )
    }

    /** Main-safe Plan write for Compose / UI coroutines. */
    suspend fun addAsync(
        title: String,
        details: String,
        scheduledNote: String? = null,
        status: PlanTaskStatus = PlanTaskStatus.PLANNED,
        lastCompletedStep: String? = null,
        unconfirmedTelegramSends: List<UnconfirmedTelegramSend> = emptyList(),
        nowMs: Long = System.currentTimeMillis(),
    ): PlanMutationResult<PlanTask> = onDiskAsync {
        addLocked(
            title = title,
            details = details,
            scheduledNote = scheduledNote,
            status = status,
            lastCompletedStep = lastCompletedStep,
            unconfirmedTelegramSends = unconfirmedTelegramSends,
            nowMs = nowMs,
        )
    }

    @Suppress("LongParameterList")
    private fun addLocked(
        title: String,
        details: String,
        scheduledNote: String?,
        status: PlanTaskStatus,
        lastCompletedStep: String?,
        unconfirmedTelegramSends: List<UnconfirmedTelegramSend>,
        nowMs: Long,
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
        blockedByUnreadableStoreLocked()?.let { return it }
        val next = _tasks.value + task
        return when (val commit = commitLocked(next)) {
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

    fun edit(
        id: String,
        title: String? = null,
        details: String? = null,
        scheduledNote: String? = null,
        status: PlanTaskStatus? = null,
        lastCompletedStep: String? = null,
        clearLastStep: Boolean = false,
        unconfirmedTelegramSends: List<UnconfirmedTelegramSend>? = null,
        clearUnconfirmedTelegramSends: Boolean = false,
        nowMs: Long = System.currentTimeMillis(),
    ): PlanMutationResult<PlanTask> = syncBridge("PlanRepository.edit") {
        editAsync(
            id = id,
            title = title,
            details = details,
            scheduledNote = scheduledNote,
            status = status,
            lastCompletedStep = lastCompletedStep,
            clearLastStep = clearLastStep,
            unconfirmedTelegramSends = unconfirmedTelegramSends,
            clearUnconfirmedTelegramSends = clearUnconfirmedTelegramSends,
            nowMs = nowMs,
        )
    }

    suspend fun editAsync(
        id: String,
        title: String? = null,
        details: String? = null,
        scheduledNote: String? = null,
        status: PlanTaskStatus? = null,
        lastCompletedStep: String? = null,
        clearLastStep: Boolean = false,
        unconfirmedTelegramSends: List<UnconfirmedTelegramSend>? = null,
        clearUnconfirmedTelegramSends: Boolean = false,
        nowMs: Long = System.currentTimeMillis(),
    ): PlanMutationResult<PlanTask> = onDiskAsync {
        editLocked(
            id = id,
            title = title,
            details = details,
            scheduledNote = scheduledNote,
            status = status,
            lastCompletedStep = lastCompletedStep,
            clearLastStep = clearLastStep,
            unconfirmedTelegramSends = unconfirmedTelegramSends,
            clearUnconfirmedTelegramSends = clearUnconfirmedTelegramSends,
            nowMs = nowMs,
        )
    }

    @Suppress("LongParameterList")
    private fun editLocked(
        id: String,
        title: String?,
        details: String?,
        scheduledNote: String?,
        status: PlanTaskStatus?,
        lastCompletedStep: String?,
        clearLastStep: Boolean,
        unconfirmedTelegramSends: List<UnconfirmedTelegramSend>?,
        clearUnconfirmedTelegramSends: Boolean,
        nowMs: Long,
    ): PlanMutationResult<PlanTask> {
        blockedByUnreadableStoreLocked()?.let { return it }
        val index = findIndexByIdLocked(id) ?: return PlanMutationResult.NotFound
        val current = _tasks.value[index]
        // A queued callback must never reopen a terminal row. Check under the same
        // lock as commit, including for synchronous compatibility methods.
        if (status != null && status != current.status && !current.toDomain().status.unfinished) {
            return PlanMutationResult.Stale
        }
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
        return when (val commit = commitLocked(next)) {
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

    /**
     * Deletes by exact [id]. When [consent] is set, title/details must still match
     * under the lock or the result is [PlanMutationResult.Stale] and nothing changes.
     */
    fun delete(id: String, consent: PlanConsentSnapshot? = null): PlanMutationResult<Unit> =
        syncBridge("PlanRepository.delete") { deleteAsync(id, consent) }

    suspend fun deleteAsync(
        id: String,
        consent: PlanConsentSnapshot? = null,
    ): PlanMutationResult<Unit> = onDiskAsync { deleteLocked(id, consent) }

    private fun deleteLocked(id: String, consent: PlanConsentSnapshot?): PlanMutationResult<Unit> {
        blockedByUnreadableStoreLocked()?.let { return it }
        val index = findIndexByIdLocked(id) ?: return PlanMutationResult.NotFound
        val removed = _tasks.value[index]
        if (consent != null && !consent.matches(removed)) {
            VoxDebugLog.i(TAG, "delete stale id=$id")
            return PlanMutationResult.Stale
        }
        val next = _tasks.value.toMutableList().also { it.removeAt(index) }
        return when (val commit = commitLocked(next)) {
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

    /**
     * Exact id only. Use [lookup] for spoken labels.
     * Pure in-memory after [load] — safe on the main thread (no disk bootstrap).
     */
    fun find(id: String): PlanTask? {
        val needle = id.trim()
        if (needle.isEmpty()) return null
        if (_loadHealth.value is PlanLoadHealth.Unrecoverable) return null
        return _tasks.value.firstOrNull { it.id == needle }
    }

    /**
     * Immediate in-memory status for stop/pause UX before a durable async commit.
     * Does not touch disk; a later Async write must still persist.
     */
    fun publishOptimisticStatus(
        id: String,
        status: PlanTaskStatus,
        lastCompletedStep: String? = null,
        clearUnconfirmedTelegramSends: Boolean = false,
        nowMs: Long = System.currentTimeMillis(),
    ): PlanTask? {
        val needle = id.trim()
        if (needle.isEmpty()) return null
        val index = _tasks.value.indexOfFirst { it.id == needle }
        if (index < 0) return null
        val current = _tasks.value[index]
        val updated = current.copy(
            status = status,
            lastCompletedStep = lastCompletedStep ?: current.lastCompletedStep,
            unconfirmedTelegramSends = if (clearUnconfirmedTelegramSends) {
                emptyList()
            } else {
                current.unconfirmedTelegramSends
            },
            updatedAt = nowMs,
        )
        _tasks.value = _tasks.value.toMutableList().also { it[index] = updated }
        return updated
    }

    /**
     * Read-only fuzzy resolution. Never mutates. Logs only kind + counts.
     * Memory snapshot after [load] / suspend mutations — no blocking I/O.
     */
    fun lookup(query: String, excludeFuzzyIds: Set<String> = emptySet()): PlanLookupResult {
        when (val health = _loadHealth.value) {
            is PlanLoadHealth.IoError -> return PlanLookupResult.StoreUnreadable(health.kind)
            PlanLoadHealth.Unrecoverable -> return PlanLookupResult.StoreUnreadable("Unrecoverable")
            else -> Unit
        }
        val needle = query.trim()
        if (needle.isEmpty()) return PlanLookupResult.NotFound

        val byId = _tasks.value.firstOrNull { it.id == needle }
        if (byId != null) {
            VoxDebugLog.i(TAG, "lookup kind=unique_id")
            return PlanLookupResult.Unique(byId)
        }

        // A selected row can disappear while Vox waits for the user's answer.
        // Never reinterpret its UUID as text in some other task.
        if (TASK_UUID.matches(needle)) return PlanLookupResult.NotFound

        val searchable = _tasks.value.filter { it.id !in excludeFuzzyIds }
        resolveLevel(searchable.filter { it.title.equals(needle, ignoreCase = true) }, "title")
            ?.let { return it }

        val partial = searchable.filter {
            it.title.contains(needle, ignoreCase = true) ||
                it.details.contains(needle, ignoreCase = true)
        }
        return resolveLevel(partial, "partial") ?: run {
            VoxDebugLog.i(TAG, "lookup kind=not_found")
            PlanLookupResult.NotFound
        }
    }

    /**
     * At each matching level, unfinished tasks win. Finished rows are used only
     * when no unfinished task matches that level.
     */
    private fun resolveLevel(matches: List<PlanTask>, level: String): PlanLookupResult? {
        if (matches.isEmpty()) return null
        val unfinished = matches.filter { isUnfinished(it.status) }
        val pool = unfinished.ifEmpty { matches }
        return when (pool.size) {
            1 -> {
                VoxDebugLog.i(TAG, "lookup kind=unique_$level")
                PlanLookupResult.Unique(pool[0])
            }
            else -> {
                VoxDebugLog.i(TAG, "lookup kind=ambiguous_$level count=${pool.size}")
                PlanLookupResult.Ambiguous(pool)
            }
        }
    }

    private fun isUnfinished(status: PlanTaskStatus): Boolean = status == PlanTaskStatus.PLANNED ||
        status == PlanTaskStatus.IN_PROGRESS ||
        status == PlanTaskStatus.PAUSED

    fun latestPaused(): PlanTask? = _tasks.value
        .filter { it.status == PlanTaskStatus.PAUSED }
        .maxByOrNull { it.updatedAt }

    fun savePausedFromRun(
        instruction: String,
        title: String?,
        lastCompletedStep: String?,
        existingTaskId: String? = null,
        unconfirmedTelegramSends: List<UnconfirmedTelegramSend>? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): PlanMutationResult<PlanTask> = syncBridge("PlanRepository.savePausedFromRun") {
        savePausedFromRunAsync(
            instruction = instruction,
            title = title,
            lastCompletedStep = lastCompletedStep,
            existingTaskId = existingTaskId,
            unconfirmedTelegramSends = unconfirmedTelegramSends,
            nowMs = nowMs,
        )
    }

    suspend fun savePausedFromRunAsync(
        instruction: String,
        title: String?,
        lastCompletedStep: String?,
        existingTaskId: String? = null,
        unconfirmedTelegramSends: List<UnconfirmedTelegramSend>? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): PlanMutationResult<PlanTask> {
        if (!existingTaskId.isNullOrBlank()) {
            when (
                val edited = editAsync(
                    id = existingTaskId,
                    status = PlanTaskStatus.PAUSED,
                    lastCompletedStep = lastCompletedStep,
                    unconfirmedTelegramSends = unconfirmedTelegramSends,
                    nowMs = nowMs,
                )
            ) {
                is PlanMutationResult.Ok -> return edited
                is PlanMutationResult.PersistFailed -> return edited
                PlanMutationResult.Stale -> return PlanMutationResult.NotFound
                PlanMutationResult.NotFound -> return PlanMutationResult.NotFound
            }
        }
        return onDiskAsync {
            blockedByUnreadableStoreLocked()?.let { return@onDiskAsync it }
            val existing = _tasks.value.firstOrNull {
                it.status == PlanTaskStatus.IN_PROGRESS &&
                    it.details.equals(instruction.trim(), ignoreCase = true)
            }
            if (existing != null) {
                return@onDiskAsync editLocked(
                    id = existing.id,
                    title = null,
                    details = null,
                    scheduledNote = null,
                    status = PlanTaskStatus.PAUSED,
                    lastCompletedStep = lastCompletedStep,
                    clearLastStep = false,
                    unconfirmedTelegramSends = unconfirmedTelegramSends,
                    clearUnconfirmedTelegramSends = false,
                    nowMs = nowMs,
                )
            }
            addLocked(
                title = title ?: deriveTitle(instruction),
                details = instruction,
                scheduledNote = null,
                status = PlanTaskStatus.PAUSED,
                lastCompletedStep = lastCompletedStep,
                unconfirmedTelegramSends = unconfirmedTelegramSends.orEmpty(),
                nowMs = nowMs,
            )
        }
    }

    fun markInProgress(
        id: String,
        unconfirmedTelegramSends: List<UnconfirmedTelegramSend>? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): PlanMutationResult<PlanTask> = edit(
        id = id,
        status = PlanTaskStatus.IN_PROGRESS,
        unconfirmedTelegramSends = unconfirmedTelegramSends,
        nowMs = nowMs,
    )

    /**
     * Ensure the durable snapshot is bootstrapped before reads/tools.
     * Safe to call while [PlanLoadHealth.Loading] or after [PlanLoadHealth.IoError].
     */
    /** @deprecated Prefer [ensureLoadedAsync] from coroutine owners. */
    fun ensureLoaded() {
        syncBridge("PlanRepository.ensureLoaded") { ensureLoadedAsync() }
    }

    suspend fun ensureLoadedAsync() {
        onDiskAsync { ensureBootstrappedLocked() }
    }

    /** @deprecated Prefer [retryLoadAsync]. */
    fun retryLoadIfIoError() {
        syncBridge("PlanRepository.retryLoadIfIoError") { retryLoadAsync() }
    }

    suspend fun retryLoadAsync() {
        onDiskAsync { ensureBootstrappedLocked() }
    }

    fun markCompleted(
        id: String,
        nowMs: Long = System.currentTimeMillis(),
    ): PlanMutationResult<PlanTask> = syncBridge("markCompleted") {
        markCompletedAsync(id, nowMs)
    }

    suspend fun markCompletedAsync(
        id: String,
        nowMs: Long = System.currentTimeMillis(),
    ): PlanMutationResult<PlanTask> = onDiskAsync {
        blockedByUnreadableStoreLocked()?.let { return@onDiskAsync it }
        val index = findIndexByIdLocked(id) ?: return@onDiskAsync PlanMutationResult.NotFound
        val current = _tasks.value[index]
        // Stop/pause durable (or optimistic) status must not lose to a late agent COMPLETED.
        if (current.status != PlanTaskStatus.IN_PROGRESS) {
            VoxDebugLog.i(
                TAG,
                "markCompleted refused — status=${current.status} id=$id",
            )
            return@onDiskAsync PlanMutationResult.Ok(current)
        }
        editLocked(
            id = id,
            title = null,
            details = null,
            scheduledNote = null,
            status = PlanTaskStatus.COMPLETED,
            lastCompletedStep = null,
            clearLastStep = false,
            unconfirmedTelegramSends = null,
            clearUnconfirmedTelegramSends = true,
            nowMs = nowMs,
        )
    }

    fun markCancelled(
        id: String,
        lastCompletedStep: String? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): PlanMutationResult<PlanTask> = edit(
        id = id,
        status = PlanTaskStatus.CANCELLED,
        lastCompletedStep = lastCompletedStep,
        clearUnconfirmedTelegramSends = true,
        nowMs = nowMs,
    )

    suspend fun markCancelledAsync(
        id: String,
        lastCompletedStep: String? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): PlanMutationResult<PlanTask> = editAsync(
        id = id,
        status = PlanTaskStatus.CANCELLED,
        lastCompletedStep = lastCompletedStep,
        clearUnconfirmedTelegramSends = true,
        nowMs = nowMs,
    )

    suspend fun markInProgressAsync(
        id: String,
        unconfirmedTelegramSends: List<UnconfirmedTelegramSend>? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): PlanMutationResult<PlanTask> = editAsync(
        id = id,
        status = PlanTaskStatus.IN_PROGRESS,
        unconfirmedTelegramSends = unconfirmedTelegramSends,
        nowMs = nowMs,
    )

    fun setUnconfirmedTelegramSends(
        id: String,
        sends: List<UnconfirmedTelegramSend>,
        nowMs: Long = System.currentTimeMillis(),
    ): PlanMutationResult<PlanTask> = edit(id = id, unconfirmedTelegramSends = sends, nowMs = nowMs)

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

    suspend fun setUnconfirmedTelegramSendsAsync(
        id: String,
        sends: List<UnconfirmedTelegramSend>,
        nowMs: Long = System.currentTimeMillis(),
    ): PlanMutationResult<PlanTask> = editAsync(
        id = id,
        unconfirmedTelegramSends = sends,
        clearUnconfirmedTelegramSends = sends.isEmpty(),
        nowMs = nowMs,
    )

    private fun findIndexByIdLocked(id: String): Int? {
        val needle = id.trim()
        if (needle.isEmpty()) return null
        return _tasks.value.indexOfFirst { it.id == needle }.takeIf { it >= 0 }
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
        val raw = try {
            if (!fs.exists(target)) return FileRead.Missing
            fs.readUtf8(target)
        } catch (t: Throwable) {
            return FileRead.IoError(t.javaClass.simpleName)
        }
        return try {
            json.decodeFromString<List<PlanTask>>(raw)
            FileRead.Text(raw)
        } catch (t: IllegalArgumentException) {
            // Decode errors must not log t.message — kotlinx.serialization may quote JSON.
            FileRead.Corrupt(t.javaClass.simpleName)
        }
    }

    private fun decodeTasks(raw: String): List<PlanTask> = json.decodeFromString(raw)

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

        if (fs.exists(backupFence)) {
            // The previous process may have committed a delete. Never restore that generation.
            staleBackupNeedsCleanup = true
            return LoadOutcome.Unrecoverable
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

    private fun removeIfPossible(target: File): Boolean = try {
        fs.deleteIfExists(target)
    } catch (e: Exception) {
        VoxDebugLog.e(TAG, "cleanup failed name=${target.name} kind=${e.javaClass.simpleName}")
        false
    }

    private fun clearLeftoverStagingLocked() {
        removeIfPossible(stagingFile)
    }

    private fun quarantineDamagedLocked(): Boolean {
        val suffix = ".corrupt.${UUID.randomUUID()}"
        val moved = mutableListOf<Pair<File, File>>()
        try {
            for (target in listOf(file, backupFile)) {
                if (!fs.exists(target)) continue
                val dest = File(target.parentFile, target.name + suffix)
                fs.atomicMove(target, dest)
                moved += target to dest
            }
            return true
        } catch (e: Exception) {
            VoxDebugLog.e(TAG, "quarantine failed kind=${e.javaClass.simpleName}")
            for ((original, saved) in moved.asReversed()) {
                try {
                    fs.atomicMove(saved, original)
                } catch (rollback: Exception) {
                    // The damaged bytes remain available under the quarantine name.
                    VoxDebugLog.e(
                        TAG,
                        "quarantine rollback failed kind=${rollback.javaClass.simpleName}",
                    )
                }
            }
            return false
        }
    }

    /**
     * Finish deferred startup (or retry IoError) before any mutation so we never
     * commit an empty in-memory snapshot over durable bytes that were not loaded yet.
     */
    private fun ensureBootstrappedLocked() {
        when (_loadHealth.value) {
            PlanLoadHealth.Loading,
            is PlanLoadHealth.IoError,
            -> bootstrapLocked()
            else -> Unit
        }
    }

    /**
     * Under Loading / IoError, bootstrap before any mutation or lookup.
     * @return PersistFailed when the store is still unreadable; null when the caller may proceed.
     */
    private fun blockedByUnreadableStoreLocked(): PlanMutationResult<Nothing>? {
        ensureBootstrappedLocked()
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
    private fun commitLocked(tasks: List<PlanTask>, restoring: Boolean = false): CommitOutcome {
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
        clearLeftoverStagingLocked()
        var createdFence = false
        try {
            fs.writeUtf8Sync(stagingFile, payload)
            if (quarantineBeforeNextWrite) {
                if (!quarantineDamagedLocked()) {
                    removeIfPossible(stagingFile)
                    return CommitOutcome.Failed("QuarantineFailed")
                }
                quarantineBeforeNextWrite = false
            }
            // Restoration copies the only good snapshot. Keep it eligible if repair fails.
            if (!restoring && fs.exists(backupFile) && !fs.exists(backupFence)) {
                createdFence = true
                fs.writeUtf8Sync(backupFence, "pending")
            }
            fs.atomicMove(stagingFile, file)
        } catch (e: Exception) {
            if (createdFence) removeIfPossible(backupFence)
            removeIfPossible(stagingFile)
            return CommitOutcome.Failed(e.javaClass.simpleName)
        }

        // Nothing after the primary commit may turn it into a failed mutation.
        refreshBackupLocked(payload)
        if (_loadHealth.value !is PlanLoadHealth.RestoredFromBackup) {
            _loadHealth.value = PlanLoadHealth.Ok
        }
        return CommitOutcome.Success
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
        if (backupMatches) {
            removeIfPossible(backupFence)
            return
        }
        // An older version may have left an unmarked stale backup on disk.
        if (fs.exists(backupFile) && !fs.exists(backupFence)) {
            try {
                fs.writeUtf8Sync(backupFence, "pending")
            } catch (e: Exception) {
                VoxDebugLog.e(TAG, "backup marker failed kind=${e.javaClass.simpleName}")
            }
        }
        refreshBackupLocked(primary)
    }

    private fun refreshBackupLocked(payload: String) {
        val backupStaging = File(file.parentFile, "$BACKUP_NAME.staging")
        try {
            removeIfPossible(backupStaging)
            fs.writeUtf8Sync(backupStaging, payload)
            fs.atomicMove(backupStaging, backupFile)
            staleBackupNeedsCleanup = false
        } catch (t: Throwable) {
            removeIfPossible(backupStaging)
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
        if (!staleBackupNeedsCleanup) removeIfPossible(backupFence)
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
        private val TASK_UUID = Regex(
            "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}",
            RegexOption.IGNORE_CASE,
        )
        private const val TAG = "Plan"
        const val FILE_NAME = "plan_tasks.json"
        const val BACKUP_NAME = "plan_tasks.json.bak"
        const val STAGING_NAME = "plan_tasks.json.staging"
        const val ORPHAN_RESTART_NOTE =
            "Прервано: приложение перезапустилось (сбой или закрытие процесса)"
    }
}
