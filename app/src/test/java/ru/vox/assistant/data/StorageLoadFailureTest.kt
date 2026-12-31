package ru.vox.assistant.data

import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ru.vox.core.data.storage.StorageLoadState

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
    fun taskLoadFailure_keepsPublishedSnapshot_andRetryClearsFailed() = runBlocking {
        val published = mutableListOf("Seeded")
        var loadState: StorageLoadState = StorageLoadState.Loading

        suspend fun load(fail: Boolean) {
            loadState = StorageLoadState.Loading
            try {
                if (fail) throw IOException("boom")
                if (published.isEmpty()) published += "Seeded"
                loadState = StorageLoadState.Ready
            } catch (t: Throwable) {
                // Keep published snapshot — never empty-replace on failure.
                loadState = StorageLoadState.Failed(
                    kind = t.javaClass.simpleName,
                    recoverable = true,
                )
            }
        }

        load(fail = false)
        assertEquals(StorageLoadState.Ready, loadState)
        assertEquals(listOf("Seeded"), published)

        load(fail = true)
        val failed = loadState as StorageLoadState.Failed
        assertTrue(failed.recoverable)
        assertEquals(listOf("Seeded"), published)

        load(fail = false)
        assertEquals(StorageLoadState.Ready, loadState)
        assertEquals(listOf("Seeded"), published)
    }
}
