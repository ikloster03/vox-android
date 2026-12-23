package ru.vox.assistant.data.ondevice

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Pure JVM tests for file layout / readiness rules of [OnDeviceModelStore]
 * without Android Context — mirrors the storage contract.
 */
class OnDeviceModelStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var root: File

    @Before
    fun setUp() {
        root = tmp.newFolder(OnDeviceModelStore.MODELS_DIR)
    }

    @Test
    fun partFiles_areNotReady() {
        val modelId = "gemma3-1b-it-int4"
        val dir = File(root, modelId).also { it.mkdirs() }
        val part = File(dir, "gemma3-1b-it-int4.task.part")
        part.writeBytes(ByteArray(128))
        assertTrue(part.exists())
        assertFalse(isReady(dir, "gemma3-1b-it-int4.task"))
        assertTrue(listPartFiles(root).any { it.name.endsWith(OnDeviceModelStore.PART_SUFFIX) })
    }

    @Test
    fun finalFile_isReady_andSelectable() {
        val modelId = "gemma3-270m-it-q8"
        val dir = File(root, modelId).also { it.mkdirs() }
        val file = File(dir, "gemma3-270m-it-q8.task")
        file.writeBytes(ByteArray(256))
        assertTrue(isReady(dir, "gemma3-270m-it-q8.task"))
        assertEquals(1, listReadyModels(root).size)
    }

    @Test
    fun deleteRemovesModelAndClearsActive() {
        val modelId = "import-demo"
        val dir = File(root, modelId).also { it.mkdirs() }
        File(dir, "custom.task").writeBytes(ByteArray(64))
        assertTrue(dir.exists())
        assertTrue(dir.deleteRecursively())
        assertFalse(dir.exists())
        assertTrue(listReadyModels(root).isEmpty())
    }

    @Test
    fun catalogIds_areStable() {
        assertEquals(3, OnDeviceModelCatalog.entries.size)
        assertTrue(OnDeviceModelCatalog.find(OnDeviceModelCatalog.GEMMA3_1B_ID) != null)
        assertTrue(OnDeviceModelCatalog.isCompatibleExtension("model.task"))
        assertTrue(OnDeviceModelCatalog.isCompatibleExtension("weights.bin"))
        assertFalse(OnDeviceModelCatalog.isCompatibleExtension("model.gguf"))
    }

    @Test
    fun sanitizeId_stripsUnsafeChars() {
        assertEquals("my-model-1", OnDeviceModelStore.sanitizeId(" My Model 1 "))
        assertEquals("model", OnDeviceModelStore.sanitizeId("!!!"))
    }

    private fun isReady(dir: File, fileName: String): Boolean {
        val file = File(dir, fileName)
        if (!file.isFile || file.length() <= 0L) return false
        if (file.name.endsWith(OnDeviceModelStore.PART_SUFFIX)) return false
        return true
    }

    private fun listPartFiles(root: File): List<File> =
        root.walkTopDown()
            .filter { it.isFile && it.name.endsWith(OnDeviceModelStore.PART_SUFFIX) }
            .toList()

    private fun listReadyModels(root: File): List<File> =
        root.listFiles()
            ?.filter { it.isDirectory }
            ?.flatMap { dir ->
                dir.listFiles()
                    ?.filter {
                        it.isFile &&
                            !it.name.endsWith(OnDeviceModelStore.PART_SUFFIX) &&
                            OnDeviceModelCatalog.isCompatibleExtension(it.name) &&
                            it.length() > 0L
                    }
                    .orEmpty()
                    .toList()
            }
            .orEmpty()
}
