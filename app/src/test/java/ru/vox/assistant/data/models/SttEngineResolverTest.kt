package ru.vox.assistant.data.models

import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import ru.vox.core.audio.tinyasr.TinyAsrNative

class SttEngineResolverTest {

    private lateinit var root: File
    private lateinit var storage: FileModelStorageForTest

    @Before
    fun setUp() {
        root = createTempDir(prefix = "stt-resolver")
        storage = FileModelStorageForTest(root)
        TinyAsrNative.resetForTests(availableOverride = false, error = "test_unloaded")
    }

    @After
    fun tearDown() {
        TinyAsrNative.resetForTests()
        root.deleteRecursively()
    }

    @Test
    fun onDeviceRuntimeNotReady_onlySystemSttSelectable() {
        TinyAsrNative.resetForTests(availableOverride = false, error = "missing")
        assertFalse(SttEngineResolver.isOnDeviceSttRuntimeReady())
        assertTrue(SttEngineResolver.isSelectableAsActiveStt(ModelCatalog.SYSTEM_STT_ID))
        assertFalse(SttEngineResolver.isSelectableAsActiveStt(ModelCatalog.TINYASR_EN_RU_UK_ID, storage))
        assertFalse(SttEngineResolver.isSelectableAsActiveStt(ModelCatalog.WHISPER_SMALL_ID))
        assertFalse(SttEngineResolver.isSelectableAsActiveStt(ModelCatalog.GIGA_AM_ID))
    }

    @Test
    fun tinyasrSelectable_whenNativeReadyAndPackPresent() {
        TinyAsrNative.resetForTests(availableOverride = true)
        storage.writePack()
        assertTrue(SttEngineResolver.isOnDeviceSttRuntimeReady())
        assertTrue(SttEngineResolver.isSelectableAsActiveStt(ModelCatalog.TINYASR_EN_RU_UK_ID, storage))
    }

    @Test
    fun resolveActiveStt_fallsBackFromWhisperToAndroid() {
        val prefs = FakePrefs(ModelCatalog.WHISPER_SMALL_ID)
        val effective = SttEngineResolver.resolveActiveSttModelId(prefs, storage)
        assertEquals(ModelCatalog.SYSTEM_STT_ID, effective)
        assertEquals(ModelCatalog.SYSTEM_STT_ID, prefs.activeSttModelId)
    }

    @Test
    fun resolveActiveStt_fallsBackWhenTinyAsrNativeMissing() {
        TinyAsrNative.resetForTests(availableOverride = false, error = "UnsatisfiedLinkError")
        storage.writePack()
        val prefs = FakePrefs(ModelCatalog.TINYASR_EN_RU_UK_ID)
        assertEquals(
            ModelCatalog.SYSTEM_STT_ID,
            SttEngineResolver.resolveActiveSttModelId(prefs, storage),
        )
    }

    @Test
    fun resolveActiveStt_keepsTinyAsrWhenReady() {
        TinyAsrNative.resetForTests(availableOverride = true)
        storage.writePack()
        val prefs = FakePrefs(ModelCatalog.TINYASR_EN_RU_UK_ID)
        assertEquals(
            ModelCatalog.TINYASR_EN_RU_UK_ID,
            SttEngineResolver.resolveActiveSttModelId(prefs, storage),
        )
    }

    @Test
    fun resolveActiveStt_keepsSystemSelection() {
        val prefs = FakePrefs(ModelCatalog.SYSTEM_STT_ID)
        assertEquals(
            ModelCatalog.SYSTEM_STT_ID,
            SttEngineResolver.resolveActiveSttModelId(prefs, storage),
        )
    }

    @Test
    fun diagnosticsLine_tinyasrLoaded() {
        TinyAsrNative.resetForTests(availableOverride = true)
        storage.writePack()
        val prefs = FakePrefs(ModelCatalog.TINYASR_EN_RU_UK_ID)
        assertEquals(
            "tinyasr (model=en-ru-uk, loaded=yes)",
            SttEngineResolver.diagnosticsSttLine(prefs, storage),
        )
    }

    private class FakePrefs(initial: String) : ModelPrefs {
        override var wifiOnly: Boolean = true
        override var activeSttModelId: String = initial
        override var activeLlmModelId: String? = null
        override var preferredRecognitionService: String = ""
        override fun customUrl(modelId: String): String? = null
        override fun setCustomUrl(modelId: String, url: String?) = Unit
        override fun resolveUrl(model: CatalogModel): String? = null
    }

    private class FileModelStorageForTest(private val root: File) : ModelStorage {
        override fun modelsRoot(): File = File(root, "models").also { it.mkdirs() }
        override fun modelDir(modelId: String): File = File(modelsRoot(), modelId).also { it.mkdirs() }
        override fun targetFile(modelId: String, fileName: String): File = File(modelDir(modelId), fileName)
        override fun partFile(modelId: String, fileName: String): File =
            File(modelDir(modelId), "$fileName${FileModelStorage.PART_SUFFIX}")
        override fun isDownloaded(modelId: String, fileName: String): Boolean {
            val file = targetFile(modelId, fileName)
            return file.isFile && file.length() > 0L
        }
        override fun deleteModel(modelId: String): Boolean =
            File(modelsRoot(), modelId).deleteRecursively()
        override fun freeBytes(): Long = 1L
        override fun usedByVoxModelsBytes(): Long = 0L

        fun writePack() {
            targetFile(TinyAsrModelPack.MODEL_ID, TinyAsrModelPack.ASR_FILE).writeText("asr")
            targetFile(TinyAsrModelPack.MODEL_ID, TinyAsrModelPack.VAD_FILE).writeText("vad")
        }
    }
}
