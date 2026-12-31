package ru.vox.assistant.data

import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PlanRepositoryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    private fun planFile(): File = File(tmp.root, PlanRepository.FILE_NAME)

    private fun backupFile(): File = File(tmp.root, PlanRepository.BACKUP_NAME)

    private fun repo(fs: PlanFileSystem = RealPlanFileSystem): PlanRepository = runBlocking {
        PlanRepository(planFile(), fs).also { it.load() }
    }

    @Test
    fun crud_persistsAcrossReload() {
        val first = repo()
        val added = first.add(title = "Мама", details = "Написать маме", scheduledNote = "вечером")
            .requireOk()
        assertEquals(PlanTaskStatus.PLANNED, added.status)

        first.edit(id = added.id, details = "Написать маме привет").requireOk()
        assertTrue(first.delete("несуществующая") is PlanMutationResult.NotFound)

        val reloaded = repo()
        val found = reloaded.find(added.id)
        assertNotNull(found)
        assertEquals("Написать маме привет", found!!.details)
        assertEquals("вечером", found.scheduledNote)

        assertTrue(reloaded.delete(added.id).isOk)
        assertNull(repo().find(added.id))
    }

    @Test
    fun savePausedFromRun_andResume() {
        val repository = repo()
        val paused = repository.savePausedFromRun(
            instruction = "Отправь в Telegram маме привет",
            title = "Telegram мама",
            lastCompletedStep = "Открываю Telegram",
        ).requireOk()
        assertEquals(PlanTaskStatus.PAUSED, paused.status)
        assertEquals("Открываю Telegram", paused.lastCompletedStep)
        assertEquals(paused.id, repository.latestPaused()?.id)

        val resumed = repository.markInProgress(paused.id).requireOk()
        assertEquals(PlanTaskStatus.IN_PROGRESS, resumed.status)
        assertEquals(1, repository.activeOrPausedCount())
    }

    @Test
    fun formatListForTool_includesLastStep() {
        val repository = repo()
        repository.add(title = "Завтра", details = "Позвонить").requireOk()
        repository.savePausedFromRun(
            instruction = "Написать",
            title = "Пауза",
            lastCompletedStep = "Ввожу текст",
        ).requireOk()
        val text = repository.formatListForTool()
        assertTrue(text.contains("Завтра"))
        assertTrue(text.contains("последний шаг: Ввожу текст"))
    }

    @Test
    fun orphanedInProgress_recoveredToPausedOnReload() {
        val file = planFile()
        val first = runBlocking { PlanRepository(file).also { it.load() } }
        val active = first.add(
            title = "Время",
            details = "Скажи сколько сейчас времени",
            status = PlanTaskStatus.IN_PROGRESS,
        ).requireOk()
        assertEquals(PlanTaskStatus.IN_PROGRESS, active.status)

        val reloaded = runBlocking { PlanRepository(file).also { it.load() } }
        val found = reloaded.find(active.id)
        assertNotNull(found)
        assertEquals(PlanTaskStatus.PAUSED, found!!.status)
        assertTrue(
            found.lastCompletedStep!!.contains(PlanRepository.ORPHAN_RESTART_NOTE),
        )
    }

    @Test
    fun currentReleaseShapedFile_loadsUnchanged() {
        val createdAt = 1_700_000_000_000L
        val fixture = listOf(
            PlanTask(
                id = "fixed-id-1",
                title = "Fixture",
                details = "Keep fields stable",
                status = PlanTaskStatus.PLANNED,
                lastCompletedStep = null,
                scheduledNote = "tonight",
                unconfirmedTelegramSends = emptyList(),
                createdAt = createdAt,
                updatedAt = createdAt,
            ),
        )
        planFile().writeText(json.encodeToString(fixture))
        val loaded = repo().find("fixed-id-1")
        assertNotNull(loaded)
        assertEquals("Fixture", loaded!!.title)
        assertEquals("Keep fields stable", loaded.details)
        assertEquals("tonight", loaded.scheduledNote)
        assertEquals(createdAt, loaded.createdAt)
        assertEquals(PlanTaskStatus.PLANNED, loaded.status)
        assertTrue(loaded.unconfirmedTelegramSends.isEmpty())
    }

    @Test
    fun newerUnknownFields_areTolerated() {
        planFile().writeText(
            """
            [
              {
                "id": "id-2",
                "title": "Future",
                "details": "Has extra",
                "status": "PLANNED",
                "lastCompletedStep": null,
                "scheduledNote": null,
                "unconfirmedTelegramSends": [],
                "createdAt": 1,
                "updatedAt": 1,
                "brandNewFieldFromFuture": {"nested": true}
              }
            ]
            """.trimIndent(),
        )
        val task = repo().find("id-2")
        assertNotNull(task)
        assertEquals("Future", task!!.title)
    }

    @Test
    fun writeFailsBeforeReplacement_leavesSnapshotAndReportsFailed() {
        val fs = ControllablePlanFileSystem()
        val first = repo(fs)
        val kept = first.add(title = "Keep", details = "stay").requireOk()
        val before = planFile().readText()

        fs.failNextWrite = true
        fs.shortWriteBytes = 3
        val failed = first.add(title = "Lost", details = "should not commit")
        assertTrue(failed is PlanMutationResult.PersistFailed)
        assertEquals(1, first.list().size)
        assertEquals(kept.id, first.list().single().id)
        assertEquals(before, planFile().readText())

        val reloaded = repo()
        assertEquals(1, reloaded.list().size)
        assertEquals(kept.id, reloaded.list().single().id)
        assertNull(reloaded.list().find { it.title == "Lost" })
    }

    @Test
    fun moveFailsBeforeReplacement_leavesSnapshot() {
        val fs = ControllablePlanFileSystem()
        val first = repo(fs)
        val kept = first.add(title = "A", details = "a").requireOk()
        fs.failNextMove = true
        assertTrue(first.add(title = "B", details = "b") is PlanMutationResult.PersistFailed)
        assertEquals(listOf(kept.id), first.list().map { it.id })
        assertEquals(kept.id, repo().list().single().id)
    }

    @Test
    fun failureBetweenReplacementAndBackupRefresh_thenRestartKeepsMutation() {
        val fs = ControllablePlanFileSystem()
        val first = repo(fs)
        first.add(title = "One", details = "1").requireOk()

        // Primary replace succeeds; backup refresh write fails (best-effort).
        fs.failWriteNameContains = PlanRepository.BACKUP_NAME
        val second = first.add(title = "Two", details = "2").requireOk()
        assertEquals(2, first.list().size)

        val reloaded = repo()
        assertEquals(2, reloaded.list().size)
        assertNotNull(reloaded.find(second.id))
    }

    @Test
    fun corruptPrimary_validBackup_restoresAndRecoversOrphans() {
        val first = repo()
        val active = first.add(
            title = "Active",
            details = "running",
            status = PlanTaskStatus.IN_PROGRESS,
        ).requireOk()
        // Simulate committed backup with the IN_PROGRESS row, then corrupt primary.
        backupFile().writeText(planFile().readText())
        planFile().writeText("{not-json")

        val restored = repo()
        assertTrue(restored.loadHealth.value is PlanLoadHealth.RestoredFromBackup)
        val found = restored.find(active.id)
        assertNotNull(found)
        assertEquals(PlanTaskStatus.PAUSED, found!!.status)
        assertTrue(found.lastCompletedStep!!.contains(PlanRepository.ORPHAN_RESTART_NOTE))
        // Primary rewritten from backup+recovery.
        assertTrue(planFile().exists())
        assertFalse(planFile().readText().contains("{not-json"))
    }

    @Test
    fun bothCorrupt_thenAddQuarantinesAndStartsFresh() {
        planFile().writeText("CORRUPT_PRIMARY")
        backupFile().writeText("CORRUPT_BACKUP")
        val primaryBefore = planFile().readText()
        val backupBefore = backupFile().readText()

        val broken = repo()
        assertEquals(PlanLoadHealth.Unrecoverable, broken.loadHealth.value)
        assertTrue(broken.list().isEmpty())
        assertEquals(primaryBefore, planFile().readText())
        assertEquals(backupBefore, backupFile().readText())

        val added = broken.add(title = "Fresh", details = "new plan").requireOk()
        assertEquals(PlanLoadHealth.Ok, broken.loadHealth.value)
        assertEquals(1, broken.list().size)
        assertEquals(added.id, broken.list().single().id)

        val quarantined = tmp.root.listFiles()?.filter { it.name.contains(".corrupt.") }.orEmpty()
        assertTrue(quarantined.size >= 2)
        assertTrue(quarantined.any { it.readText() == "CORRUPT_PRIMARY" })
        assertTrue(quarantined.any { it.readText() == "CORRUPT_BACKUP" })

        val reloaded = repo()
        assertEquals(1, reloaded.list().size)
        assertEquals(added.id, reloaded.list().single().id)
    }

    @Test
    fun firstRun_emptyPlanNoError() {
        val fresh = repo()
        assertEquals(PlanLoadHealth.Ok, fresh.loadHealth.value)
        assertTrue(fresh.list().isEmpty())
        assertFalse(planFile().exists())
        assertFalse(backupFile().exists())
    }

    @Test
    fun emptyValidList_doesNotFallBackToBackup() {
        planFile().writeText("[]")
        // Stale backup still has a task — must not resurrect.
        backupFile().writeText(
            json.encodeToString(
                listOf(
                    PlanTask(
                        id = "ghost",
                        title = "Ghost",
                        details = "should not appear",
                        unconfirmedTelegramSends = listOf(
                            UnconfirmedTelegramSend(chatNorm = "мама", textNorm = "секрет"),
                        ),
                    ),
                ),
            ),
        )
        val loaded = repo()
        assertEquals(PlanLoadHealth.Ok, loaded.loadHealth.value)
        assertTrue(loaded.list().isEmpty())
    }

    @Test
    fun deleteThenRestoreFromBackup_doesNotResurrectTaskOrMessageText() {
        val first = repo()
        val task = first.add(title = "Temp", details = "remove me").requireOk()
        first.setUnconfirmedTelegramSends(
            task.id,
            listOf(UnconfirmedTelegramSend(chatNorm = "chat", textNorm = "secret-text")),
        ).requireOk()
        first.delete(task.id).requireOk()
        assertTrue(first.list().isEmpty())

        // Backup refreshed to same committed (empty) content — restoring cannot resurrect.
        val reloaded = repo()
        assertTrue(reloaded.list().isEmpty())
        assertFalse(planFile().readText().contains("secret-text"))
        assertFalse(backupFile().readText().contains("secret-text"))
    }

    @Test
    fun leftoverStaging_isClearedOnLoad() {
        val first = repo()
        first.add(title = "Ok", details = "ok").requireOk()
        val staging = File(tmp.root, PlanRepository.STAGING_NAME)
        staging.writeText("partial")
        val reloaded = repo()
        assertEquals(1, reloaded.list().size)
        assertFalse(staging.exists())
    }

    @Test
    fun addWhileIoErrorStillFailing_leavesBothFilesByteIdentical() {
        val fs = ControllablePlanFileSystem()
        val first = repo(fs)
        first.add(title = "Keep", details = "stay").requireOk()
        val primaryBytes = planFile().readBytes()
        val backupBytes = backupFile().readBytes()

        fs.failReads = true
        fs.failReadNameContains = PlanRepository.FILE_NAME
        val broken = runBlocking { PlanRepository(planFile(), fs).also { it.load() } }
        assertTrue(broken.loadHealth.value is PlanLoadHealth.IoError)
        val failed = broken.add(title = "New", details = "must not wipe")
        assertTrue(failed is PlanMutationResult.PersistFailed)
        assertTrue(primaryBytes.contentEquals(planFile().readBytes()))
        assertTrue(backupBytes.contentEquals(backupFile().readBytes()))
    }

    @Test
    fun addAfterIoErrorRecovery_keepsOldTasksPlusNew() {
        val fs = ControllablePlanFileSystem()
        val first = repo(fs)
        val kept = first.add(title = "Keep", details = "stay").requireOk()

        fs.failReads = true
        fs.failReadNameContains = PlanRepository.FILE_NAME
        val broken = runBlocking { PlanRepository(planFile(), fs).also { it.load() } }
        assertTrue(broken.loadHealth.value is PlanLoadHealth.IoError)
        fs.failReads = false
        val added = broken.add(title = "New", details = "after recovery").requireOk()
        assertEquals(2, broken.list().size)
        assertNotNull(broken.find(kept.id))
        assertNotNull(broken.find(added.id))
        assertEquals(2, repo().list().size)
    }

    @Test
    fun quarantineMoveFailure_failsMutationAndKeepsDamagedFiles() {
        planFile().writeText("CORRUPT_PRIMARY")
        backupFile().writeText("CORRUPT_BACKUP")
        val fs = ControllablePlanFileSystem()
        val broken = runBlocking { PlanRepository(planFile(), fs).also { it.load() } }
        assertEquals(PlanLoadHealth.Unrecoverable, broken.loadHealth.value)
        fs.failMoveTargetContains = ".corrupt."
        val failed = broken.add(title = "Fresh", details = "no")
        assertTrue(failed is PlanMutationResult.PersistFailed)
        assertEquals("CORRUPT_PRIMARY", planFile().readText())
        assertEquals("CORRUPT_BACKUP", backupFile().readText())
        assertTrue(broken.list().isEmpty())
    }

    @Test
    fun primaryCorrupt_backupIoError_reportsIoErrorWithoutQuarantine() {
        val fs = ControllablePlanFileSystem()
        val seed = repo()
        seed.add(title = "Safe", details = "backup").requireOk()
        backupFile().writeText(planFile().readText())
        planFile().writeText("{not-json")
        fs.failReads = true
        fs.failReadNameContains = PlanRepository.BACKUP_NAME
        val loaded = runBlocking { PlanRepository(planFile(), fs).also { it.load() } }
        assertTrue(loaded.loadHealth.value is PlanLoadHealth.IoError)
        assertEquals("{not-json", planFile().readText())
        assertTrue(backupFile().exists())
        val failed = loaded.add(title = "X", details = "y")
        assertTrue(failed is PlanMutationResult.PersistFailed)
        assertEquals("{not-json", planFile().readText())
        assertTrue(tmp.root.listFiles()?.none { it.name.contains(".corrupt.") } == true)
    }

    @Test
    fun deleteWithFailedBackupRefresh_doesNotResurrectAfterPrimaryCorrupt() {
        val fs = ControllablePlanFileSystem()
        val first = repo(fs)
        val task = first.add(title = "Temp", details = "remove me").requireOk()
        first.setUnconfirmedTelegramSends(
            task.id,
            listOf(UnconfirmedTelegramSend(chatNorm = "chat", textNorm = "secret-text")),
        ).requireOk()
        fs.failWriteNameContains = PlanRepository.BACKUP_NAME
        first.delete(task.id).requireOk()
        assertTrue(first.list().isEmpty())
        assertFalse(backupFile().exists() && backupFile().readText().contains("secret-text"))

        planFile().writeText("{broken")
        val reloaded = repo()
        assertTrue(reloaded.list().none { it.id == task.id })
        assertFalse(
            reloaded.list().any { sends ->
                sends.unconfirmedTelegramSends.any { it.textNorm == "secret-text" }
            },
        )
    }

    @Test
    fun restartAfterBackupRefreshAndCleanupFail_neverRestoresDeletedSend() {
        val fs = ControllablePlanFileSystem()
        val first = repo(fs)
        val task = first.add(
            title = "Temp",
            details = "remove me",
            unconfirmedTelegramSends = listOf(UnconfirmedTelegramSend("chat", "secret-text")),
        ).requireOk()
        fs.failWriteNameContains = PlanRepository.BACKUP_NAME
        fs.failDeleteNameContains = PlanRepository.BACKUP_NAME
        first.delete(task.id).requireOk()
        assertTrue(backupFile().exists())
        planFile().writeText("{broken")
        val restarted = repo()
        assertTrue(restarted.list().isEmpty())
        assertTrue(restarted.loadHealth.value is PlanLoadHealth.Unrecoverable)
        val fresh = restarted.add("New", "after recovery").requireOk()
        assertEquals(fresh.id, repo().list().single().id)
        assertFalse(backupFile().readText().contains("secret-text"))
    }

    @Test
    fun failedPrimaryReplacement_keepsBackupEligible() {
        val fs = ControllablePlanFileSystem()
        val first = repo(fs)
        val kept = first.add("Keep", "details").requireOk()
        fs.failNextMove = true
        assertTrue(first.delete(kept.id) is PlanMutationResult.PersistFailed)
        planFile().writeText("{broken")
        assertEquals(kept.id, repo().list().single().id)
    }

    @Test
    fun backupCleanupException_cannotUndoPublishedCommit() {
        val fs = object : PlanFileSystem by RealPlanFileSystem {
            override fun deleteIfExists(file: File): Boolean {
                if (file.name == "${PlanRepository.BACKUP_NAME}.staging") {
                    throw SecurityException("cleanup denied")
                }
                return RealPlanFileSystem.deleteIfExists(file)
            }
        }
        val store = repo(fs)
        val saved = store.add("New", "details").requireOk()
        assertEquals(saved.id, store.list().single().id)
        assertEquals(saved.id, repo().list().single().id)
    }

    @Test
    fun failedSecondQuarantineMove_keepsBothOriginalFiles() {
        val fs = ControllablePlanFileSystem()
        planFile().writeText("broken primary")
        backupFile().writeText("broken backup")
        val store = repo(fs)
        fs.failMoveTargetContains = "${PlanRepository.BACKUP_NAME}.corrupt."
        assertTrue(store.add("New", "details") is PlanMutationResult.PersistFailed)
        assertEquals("broken primary", planFile().readText())
        assertEquals("broken backup", backupFile().readText())
        store.add("New", "details").requireOk()
        assertEquals("New", repo().list().single().title)
    }

    @Test
    fun staleBackupDeleteFailure_retriesOnNextMutation() {
        val fs = ControllablePlanFileSystem()
        val first = repo(fs)
        val task = first.add(title = "Temp", details = "remove me").requireOk()
        fs.failWriteNameContains = PlanRepository.BACKUP_NAME
        fs.failDeleteNameContains = PlanRepository.BACKUP_NAME
        first.delete(task.id).requireOk()
        assertTrue(backupFile().exists())
        val blocked = first.add(title = "Next", details = "later")
        assertTrue(blocked is PlanMutationResult.PersistFailed)
        fs.failDeleteNameContains = null
        val added = first.add(title = "Next", details = "later").requireOk()
        assertEquals(added.id, first.list().single().id)
        assertFalse(backupFile().readText().contains("remove me"))
    }

    @Test
    fun staleBackupAtStartup_isRewrittenToMatchPrimary() {
        val first = repo()
        val task = first.add(title = "Temp", details = "remove me").requireOk()
        first.setUnconfirmedTelegramSends(
            task.id,
            listOf(UnconfirmedTelegramSend(chatNorm = "chat", textNorm = "secret-text")),
        ).requireOk()
        val staleBackup = backupFile().readText()
        first.delete(task.id).requireOk()
        backupFile().writeText(staleBackup)
        planFile().writeText("[]")

        val loaded = repo()
        assertTrue(loaded.list().isEmpty())
        assertEquals(PlanLoadHealth.Ok, loaded.loadHealth.value)
        assertEquals(planFile().readText(), backupFile().readText())
        assertFalse(backupFile().readText().contains("secret-text"))

        planFile().writeText("{broken")
        val reloaded = repo()
        assertTrue(reloaded.list().none { it.id == task.id })
        assertFalse(
            reloaded.list().any { row ->
                row.unconfirmedTelegramSends.any { it.textNorm == "secret-text" }
            },
        )
    }

    @Test
    fun upgradeWithOnlyPrimary_createsMatchingBackup() {
        val first = repo()
        first.add(title = "Keep", details = "stay").requireOk()
        assertTrue(backupFile().delete())
        assertFalse(backupFile().exists())

        val loaded = repo()
        assertEquals(1, loaded.list().size)
        assertEquals(PlanLoadHealth.Ok, loaded.loadHealth.value)
        assertTrue(backupFile().exists())
        assertEquals(planFile().readText(), backupFile().readText())
    }

    @Test
    fun retryLoadIfIoError_recoversWithoutMutation() {
        val fs = ControllablePlanFileSystem()
        val first = repo(fs)
        val kept = first.add(title = "Keep", details = "stay").requireOk()
        fs.failReads = true
        fs.failReadNameContains = PlanRepository.FILE_NAME
        val broken = runBlocking { PlanRepository(planFile(), fs).also { it.load() } }
        assertTrue(broken.loadHealth.value is PlanLoadHealth.IoError)
        assertTrue(broken.list().isEmpty())
        fs.failReads = false
        broken.retryLoadIfIoError()
        assertEquals(PlanLoadHealth.Ok, broken.loadHealth.value)
        assertEquals(kept.id, broken.list().single().id)
    }

    @Test
    fun primaryIoError_isNotTreatedAsCorrupt() {
        val fs = ControllablePlanFileSystem()
        val first = repo(fs)
        first.add(title = "A", details = "a").requireOk()

        val blocking = object : PlanFileSystem by fs {
            override fun readUtf8(file: File): String {
                if (file.name == PlanRepository.FILE_NAME) {
                    throw java.io.IOException("temporary")
                }
                return fs.readUtf8(file)
            }
        }
        val loaded = runBlocking { PlanRepository(planFile(), blocking).also { it.load() } }
        assertTrue(loaded.loadHealth.value is PlanLoadHealth.IoError)
        assertTrue(loaded.list().isEmpty())
        // Primary left intact for a later successful read.
        assertTrue(planFile().exists())
        assertTrue(planFile().readText().contains("\"id\""))
    }

    @Test
    fun concurrentMutations_serializeWithoutLostUpdates() {
        val repository = repo()
        val pool = Executors.newFixedThreadPool(8)
        val latch = CountDownLatch(1)
        val ok = AtomicInteger()
        repeat(40) { i ->
            pool.execute {
                latch.await()
                if (repository.add(title = "t$i", details = "d$i").isOk) {
                    ok.incrementAndGet()
                }
            }
        }
        latch.countDown()
        pool.shutdown()
        assertTrue(pool.awaitTermination(30, TimeUnit.SECONDS))
        assertEquals(ok.get(), repository.list().size)
        assertEquals(ok.get(), repo().list().size)
    }

    @Test
    fun editNotFound_distinctFromPersistFailed() {
        val fs = ControllablePlanFileSystem()
        val repository = repo(fs)
        val task = repository.add(title = "X", details = "x").requireOk()
        assertTrue(repository.edit("missing") is PlanMutationResult.NotFound)
        fs.failNextWrite = true
        assertTrue(
            repository.edit(task.id, details = "y") is PlanMutationResult.PersistFailed,
        )
        assertEquals("x", repository.find(task.id)!!.details)
    }

    @Test
    fun savePausedFromRun_persistFailed_doesNotThrow() {
        val fs = ControllablePlanFileSystem()
        val repository = repo(fs)
        val active = repository.add(
            title = "Run",
            details = "instruction",
            status = PlanTaskStatus.IN_PROGRESS,
        ).requireOk()
        fs.failNextWrite = true
        val result = repository.savePausedFromRun(
            instruction = "instruction",
            title = "Run",
            lastCompletedStep = "step",
            existingTaskId = active.id,
        )
        assertTrue(result is PlanMutationResult.PersistFailed)
        assertEquals(PlanTaskStatus.IN_PROGRESS, repository.find(active.id)!!.status)
    }
}
