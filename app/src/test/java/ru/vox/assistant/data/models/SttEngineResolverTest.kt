package ru.vox.assistant.data.models

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ru.vox.core.audio.tinyasr.TinyAsrModelHolder
import ru.vox.core.debug.VoxDebugLog

class SttEngineResolverTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val backend = TestTinyAsrBackend()
    private val holder = TinyAsrModelHolder(backend, 1)
    private val prefs = TestModelPrefs(TinyAsrModelPack.MODEL_ID)
    private lateinit var storage: TestModelStorage

    @Before
    fun setUp() {
        storage = TestModelStorage(tmp.root)
        VoxDebugLog.clear()
    }

    private fun resolve() = SttEngineResolver.resolveActiveSttModelId(prefs, storage, backend)

    private fun selectable(id: String) = SttEngineResolver.isSelectableAsActiveStt(id, storage, backend)

    @Test
    fun onlySystemAndReadyTinyAsrAreSelectable() {
        assertTrue(selectable(ModelCatalog.SYSTEM_STT_ID))
        assertFalse(selectable(TinyAsrModelPack.MODEL_ID))
        storage.writeTinyAsrPack()
        assertTrue(selectable(TinyAsrModelPack.MODEL_ID))
        assertFalse(selectable(ModelCatalog.WHISPER_SMALL_ID))
        assertFalse(selectable(ModelCatalog.GIGA_AM_ID))
        backend.available = false
        assertFalse(selectable(TinyAsrModelPack.MODEL_ID))
    }

    @Test
    fun keepsTinyAsrWhenReady() {
        storage.writeTinyAsrPack()
        assertEquals(TinyAsrModelPack.MODEL_ID, resolve())
    }

    @Test
    fun missingNativeLibraryFallsBackWithReason() {
        storage.writeTinyAsrPack()
        backend.available = false
        assertEquals(ModelCatalog.SYSTEM_STT_ID, resolve())
        assertEquals(ModelCatalog.SYSTEM_STT_ID, prefs.activeSttModelId)
        assertTrue(VoxDebugLog.formatLines().contains("UnsatisfiedLinkError"))
    }

    @Test
    fun missingOrTruncatedModelFallsBack() {
        storage.writeTinyAsrPack()
        TinyAsrModelPack.modelFiles(storage).vad.writeText("cut")
        assertEquals(ModelCatalog.SYSTEM_STT_ID, resolve())
        assertTrue(VoxDebugLog.formatLines().contains("missing or incomplete"))
    }

    @Test
    fun resolveActiveStt_fallsBackFromWhisperToAndroid() {
        prefs.activeSttModelId = ModelCatalog.WHISPER_SMALL_ID
        assertEquals(ModelCatalog.SYSTEM_STT_ID, resolve())
        assertEquals(ModelCatalog.SYSTEM_STT_ID, prefs.activeSttModelId)
    }

    @Test
    fun resolveActiveStt_keepsSystemSelection() {
        prefs.activeSttModelId = ModelCatalog.SYSTEM_STT_ID
        assertEquals(ModelCatalog.SYSTEM_STT_ID, resolve())
        assertEquals("android-speech-recognizer", SttEngineResolver.diagnosticsStt(prefs, storage, holder))
    }

    @Test
    fun diagnosticsReportsWhetherModelIsInMemory() {
        storage.writeTinyAsrPack()
        assertEquals(
            "tinyasr (model=en-ru-uk, loaded=no)",
            SttEngineResolver.diagnosticsStt(prefs, storage, holder),
        )
        holder.acquire(TinyAsrModelPack.modelFiles(storage)).close()
        assertEquals(
            "tinyasr (model=en-ru-uk, loaded=yes)",
            SttEngineResolver.diagnosticsStt(prefs, storage, holder),
        )
    }

    @Test
    fun countsDownloadedSttModels() {
        assertEquals(0, TinyAsrModelPack.downloadedSttCount(storage))
        storage.writeTinyAsrPack()
        storage.targetFile(ModelCatalog.GIGA_AM_ID, "model.int8.onnx").writeText("x")
        assertEquals(2, TinyAsrModelPack.downloadedSttCount(storage))
    }
}
