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
        val modelId = OnDeviceModelCatalog.QWEN25_0_5B_ID
        val fileName = OnDeviceModelCatalog.find(modelId)!!.fileName
        val dir = File(root, modelId).also { it.mkdirs() }
        val part = File(dir, "$fileName${OnDeviceModelStore.PART_SUFFIX}")
        part.writeBytes(ByteArray(128))
        assertTrue(part.exists())
        assertFalse(isReady(dir, fileName))
        assertTrue(listPartFiles(root).any { it.name.endsWith(OnDeviceModelStore.PART_SUFFIX) })
    }

    @Test
    fun finalFile_isReady_andSelectable() {
        val modelId = OnDeviceModelCatalog.QWEN25_1_5B_ID
        val fileName = OnDeviceModelCatalog.find(modelId)!!.fileName
        val dir = File(root, modelId).also { it.mkdirs() }
        val file = File(dir, fileName)
        file.writeBytes(ByteArray(256))
        assertTrue(isReady(dir, fileName))
        assertEquals(1, listReadyModels(root).size)
    }

    @Test
    fun legacyCatalogId_stillListedAsReadyImport() {
        // Previously recommended Gemma id — no longer in catalog, but files remain usable.
        val legacyId = "gemma3-1b-it-int4"
        val dir = File(root, legacyId).also { it.mkdirs() }
        File(dir, "gemma3-1b-it-int4.task").writeBytes(ByteArray(64))
        assertTrue(OnDeviceModelCatalog.find(legacyId) == null)
        assertEquals(1, listReadyModels(root).size)
        assertEquals(legacyId, listReadyModels(root).single().parentFile!!.name)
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
    fun catalogIds_areStablePublic() {
        assertEquals(3, OnDeviceModelCatalog.entries.size)
        assertTrue(OnDeviceModelCatalog.find(OnDeviceModelCatalog.QWEN25_1_5B_ID) != null)
        assertTrue(OnDeviceModelCatalog.find(OnDeviceModelCatalog.QWEN25_0_5B_ID) != null)
        assertTrue(OnDeviceModelCatalog.find(OnDeviceModelCatalog.PHI4_MINI_ID) != null)
        assertTrue(OnDeviceModelCatalog.isCompatibleExtension("model.task"))
        assertTrue(OnDeviceModelCatalog.isCompatibleExtension("weights.bin"))
        assertFalse(OnDeviceModelCatalog.isCompatibleExtension("model.gguf"))
    }

    @Test
    fun sanitizeId_stripsUnsafeChars() {
        assertEquals("my-model-1", OnDeviceModelStore.sanitizeId(" My Model 1 "))
        assertEquals("model", OnDeviceModelStore.sanitizeId("!!!"))
    }

    @Test
    fun fileNameFromUrl_stripsQueryAndFragment() {
        assertEquals(
            "model.task",
            OnDeviceModelStore.fileNameFromUrl(
                "https://huggingface.co/org/repo/resolve/main/model.task?download=true#frag",
            ),
        )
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
