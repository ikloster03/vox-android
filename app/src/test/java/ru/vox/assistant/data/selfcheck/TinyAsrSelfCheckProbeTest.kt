package ru.vox.assistant.data.selfcheck

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ru.vox.assistant.data.models.ModelCatalog
import ru.vox.assistant.data.models.TestModelPrefs
import ru.vox.assistant.data.models.TestModelStorage
import ru.vox.assistant.data.models.TestTinyAsrBackend
import ru.vox.assistant.data.models.TinyAsrModelPack
import ru.vox.assistant.data.models.writeTinyAsrPack
import ru.vox.core.audio.tinyasr.TinyAsrException
import ru.vox.core.audio.tinyasr.TinyAsrModelHolder
import ru.vox.core.debug.SelfCheckRedactor

class TinyAsrSelfCheckProbeTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val backend = TestTinyAsrBackend()
    private val holder = TinyAsrModelHolder(backend, 1)
    private lateinit var storage: TestModelStorage

    @Before
    fun setUp() {
        storage = TestModelStorage(tmp.root)
    }

    private fun probe() = TinyAsrSelfCheckProbe.run(TestModelPrefs(), storage, holder)

    private fun assertFailed(result: LocalSttProbeResult, code: String) {
        assertFalse(result.ok)
        assertFalse(result.skipped)
        assertFalse(result.warnRuntimeNotReady)
        assertTrue(result.downloadedCount > 0)
        assertTrue(result.note, Regex("^engine=tinyasr model=en-ru-uk initMs=\\d+ ").containsMatchIn(result.note))
        assertTrue(result.note, result.note.endsWith("error=$code"))
        assertReleased()
    }

    private fun assertReleased() {
        assertEquals(0, backend.liveSessions)
        assertEquals(0, backend.liveModels)
    }

    @Test
    fun skipsWhenNotDownloaded() {
        val result = probe()
        assertTrue(result.skipped)
        assertTrue(result.note.contains("reason=not_downloaded"))
        assertEquals(0, backend.pushedSamples)
    }

    @Test
    fun passesOnSyntheticAudioEvenWhenSystemSttIsActive() {
        storage.writeTinyAsrPack()
        val result = probe()
        assertTrue(result.ok)
        assertEquals(ModelCatalog.SYSTEM_STT_ID, result.activeStt)
        assertTrue(result.note, Regex("^engine=tinyasr model=en-ru-uk initMs=\\d+ ").containsMatchIn(result.note))
        assertEquals(result.note, SelfCheckRedactor.redact(result.note))
        assertTrue(backend.pushedSamples > 0)
        assertReleased()
    }

    @Test
    fun keepsModelCachedByUser() {
        storage.writeTinyAsrPack()
        holder.acquire(TinyAsrModelPack.modelFiles(storage)).close()
        assertTrue(probe().ok)
        assertTrue(holder.isLoaded)
    }

    @Test
    fun failsWhenModelCannotLoad() {
        storage.writeTinyAsrPack()
        backend.loadError = TinyAsrException("load_failed", "corrupt")
        assertFailed(probe(), "load_failed")
    }

    @Test
    fun failsAndFreesSessionWhenDecodeFails() {
        storage.writeTinyAsrPack()
        backend.pushOutput = null
        assertFailed(probe(), "decode_failed")
    }

    @Test
    fun failsWhenNativeLibraryIsMissing() {
        storage.writeTinyAsrPack()
        backend.available = false
        assertFailed(probe(), "native_unavailable")
    }
}
