package ru.vox.assistant.data.models

import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import ru.vox.core.audio.tinyasr.TinyAsrNative
import ru.vox.core.debug.DiagnosticReport

class DiagnosticsSttLineTest {

    private lateinit var root: File
    private lateinit var storage: Storage

    @Before
    fun setUp() {
        root = createTempDir(prefix = "diag-stt")
        storage = Storage(root)
        TinyAsrNative.resetForTests(availableOverride = false)
    }

    @After
    fun tearDown() {
        TinyAsrNative.resetForTests()
        root.deleteRecursively()
    }

    @Test
    fun header_includesTinyAsrLine() {
        TinyAsrNative.resetForTests(availableOverride = true)
        storage.writePack()
        val prefs = object : ModelPrefs {
            override var wifiOnly: Boolean = true
            override var activeSttModelId: String = ModelCatalog.TINYASR_EN_RU_UK_ID
            override var activeLlmModelId: String? = null
            override var preferredRecognitionService: String = ""
            override fun customUrl(modelId: String): String? = null
            override fun setCustomUrl(modelId: String, url: String?) = Unit
            override fun resolveUrl(model: CatalogModel): String? = null
        }
        val stt = SttEngineResolver.diagnosticsSttLine(prefs, storage) +
            " downloadedStt=${TinyAsrModelPack.downloadedSttPackCount(storage)}"
        val text = DiagnosticReport.format(
            DiagnosticReport.Header(
                versionName = "0.0.0-test",
                versionCode = 1,
                androidRelease = "16",
                sdkInt = 36,
                manufacturer = "Xiaomi",
                model = "test",
                digitalAssistant = "",
                accessibilityEnabled = false,
                micPermissionGranted = true,
                sttProvider = stt,
                llmProvider = "test",
            ),
            logLines = "",
        )
        assertTrue(text.contains("STT: tinyasr (model=en-ru-uk, loaded=yes)"))
        assertTrue(text.contains("downloadedStt=1"))
        assertEquals(1, TinyAsrModelPack.downloadedSttPackCount(storage))
    }

    private class Storage(private val root: File) : ModelStorage {
        override fun modelsRoot(): File = File(root, "models").also { it.mkdirs() }
        override fun modelDir(modelId: String): File = File(modelsRoot(), modelId).also { it.mkdirs() }
        override fun targetFile(modelId: String, fileName: String): File = File(modelDir(modelId), fileName)
        override fun partFile(modelId: String, fileName: String): File =
            File(modelDir(modelId), "$fileName${FileModelStorage.PART_SUFFIX}")
        override fun isDownloaded(modelId: String, fileName: String): Boolean {
            val f = targetFile(modelId, fileName)
            return f.isFile && f.length() > 0L
        }
        override fun deleteModel(modelId: String): Boolean = File(modelsRoot(), modelId).deleteRecursively()
        override fun freeBytes(): Long = 1L
        override fun usedByVoxModelsBytes(): Long = 0L
        fun writePack() {
            targetFile(TinyAsrModelPack.MODEL_ID, TinyAsrModelPack.ASR_FILE).writeText("a")
            targetFile(TinyAsrModelPack.MODEL_ID, TinyAsrModelPack.VAD_FILE).writeText("v")
        }
    }
}
