package ru.vox.assistant.data

import java.io.File
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ru.vox.core.data.storage.StorageDispatchers

/**
 * 1.2 — Plan / task load fails at startup: retry is exposed and an empty
 * replacement is never committed over existing data.
 */
class StorageLoadFailureTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun planLoadFails_exposesRetry_andKeepsDurableBytes() = runBlocking {
        val file = File(tmp.root, PlanRepository.FILE_NAME)
        val ok = PlanRepository(file).also { it.load() }
        val kept = ok.add(title = "Keep", details = "do not wipe").requireOk()
        assertEquals(1, ok.list().size)

        val failingFs = object : PlanFileSystem by RealPlanFileSystem {
            var failReads = true
            override fun readUtf8(file: File): String {
                if (failReads) throw IOException("simulated")
                return RealPlanFileSystem.readUtf8(file)
            }
        }
        val broken = PlanRepository(file, failingFs).also { it.load() }
        assertTrue(broken.loadHealth.value is PlanLoadHealth.IoError)
        assertTrue(
            "retry control is exposed via IoError health",
            broken.loadHealth.value is PlanLoadHealth.IoError,
        )
        // Must not rewrite durable files to an empty plan on load failure.
        assertTrue(file.exists())
        assertTrue(file.readText().contains(kept.id))

        failingFs.failReads = false
        broken.retryLoadIfIoError()
        assertEquals(PlanLoadHealth.Ok, broken.loadHealth.value)
        assertEquals(kept.id, broken.find(kept.id)?.id)
    }

    @Test
    fun callbackDoesNotBlockCallerAndCannotOvertakeResume() = runBlocking {
        val caller = Thread.currentThread()
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val plan = PlanRepository(
            File(tmp.root, PlanRepository.FILE_NAME),
            storageDispatchers = StorageDispatchers(isMainThread = {
                Thread.currentThread() ===
                    caller
            }),
        )
        val id = plan.addAsync(
            "Live",
            "running",
            status = PlanTaskStatus.IN_PROGRESS,
        ).requireOk().id
        plan.persistFromCallback(
            kotlinx.coroutines.CoroutineScope(
                coroutineContext + kotlinx.coroutines.Dispatchers.IO,
            ),
        ) {
            check(Thread.currentThread() !== caller)
            started.countDown()
            check(release.await(5, TimeUnit.SECONDS))
            plan.editAsync(id = id, status = PlanTaskStatus.PAUSED).requireOk()
        }
        try {
            assertTrue(started.await(5, TimeUnit.SECONDS))
            assertEquals(PlanTaskStatus.IN_PROGRESS, plan.list().single().status)
        } finally {
            release.countDown()
        }
        plan.editAsync(id = id, status = PlanTaskStatus.IN_PROGRESS).requireOk()
        assertEquals(PlanTaskStatus.IN_PROGRESS, plan.list().single().status)
    }

    @Test
    fun delayedStartupDoesNotPauseAnAlreadyRunningTask() = runBlocking {
        val plan = PlanRepository(File(tmp.root, PlanRepository.FILE_NAME))
        val task = plan.addAsync("Live", "running", status = PlanTaskStatus.IN_PROGRESS).requireOk()
        plan.load()
        assertEquals(PlanTaskStatus.IN_PROGRESS, plan.find(task.id)?.status)
    }
}
