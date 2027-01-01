package ru.vox.assistant.data.explorer

import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AppUiMapStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun store(): AppUiMapStore = runBlocking {
        AppUiMapStore(File(tmp.root, AppUiMapStore.FILE_NAME)).also { it.load() }
    }

    private fun sample(
        pkg: String = "com.demo",
        versionCode: Long = 10L,
        versionName: String = "1.0",
        summary: String = "APP UI MAP: Demo",
    ): AppUiMap = AppUiMap(
        packageName = pkg,
        appLabel = "Demo",
        appVersionCode = versionCode,
        appVersionName = versionName,
        exploredAtMs = 100L,
        status = "COMPLETED",
        screens = listOf(
            PersistedExploredScreen(
                id = "s1",
                signature = "sig",
                title = "Home",
                elements = listOf(PersistedExplorerElement(label = "Chats")),
            ),
        ),
        promptSummary = summary,
    )

    @Test
    fun damagedFileCannotBeOverwrittenByANewEntry() = runBlocking {
        val file = File(tmp.root, AppUiMapStore.FILE_NAME).apply { writeText("{broken") }
        val store = AppUiMapStore(file)
        store.load()
        assertTrue(store.loadState.value is ru.vox.core.data.storage.StorageLoadState.Failed)
        assertTrue(runCatching { store.upsert(sample()) }.isFailure)
        assertEquals("{broken", file.readText())
    }

    @Test
    fun saveListOverwriteDelete() = runBlocking {
        val file = File(tmp.root, AppUiMapStore.FILE_NAME)
        val first = runBlocking { AppUiMapStore(file).also { it.load() } }
        first.upsert(sample())
        assertEquals(1, first.list().size)

        first.upsert(sample(versionCode = 11L, versionName = "1.1", summary = "updated"))
        assertEquals(1, first.list().size)
        assertEquals(11L, first.findByPackage("com.demo")!!.appVersionCode)
        assertEquals("updated", first.findByPackage("com.demo")!!.promptSummary)

        val reloaded = runBlocking { AppUiMapStore(file).also { it.load() } }
        assertNotNull(reloaded.findByPackage("com.demo"))
        assertEquals("1.1", reloaded.findByPackage("com.demo")!!.appVersionName)

        assertTrue(reloaded.delete("com.demo"))
        assertNull(reloaded.findByPackage("com.demo"))
        assertFalse(reloaded.delete("com.demo"))
    }

    @Test
    fun versionInvalidation_blocksPromptInjection() = runBlocking {
        val store = store()
        store.upsert(sample(versionCode = 10L))
        assertEquals("APP UI MAP: Demo", store.promptSummaryFor("com.demo", 10L))
        assertNull(store.promptSummaryFor("com.demo", 11L))
        assertNotNull(store.outdatedHintFor("com.demo", 11L, localeIsRu = true))
        assertTrue(store.findByPackage("com.demo")!!.isOutdated(11L))
        assertFalse(store.findByPackage("com.demo")!!.isOutdated(10L))
        assertEquals(1, store.outdatedCount { if (it == "com.demo") 11L else null })
    }
}
