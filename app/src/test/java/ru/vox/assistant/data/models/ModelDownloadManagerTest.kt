package ru.vox.assistant.data.models

import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import ru.vox.core.audio.tinyasr.TinyAsrNative

class ModelDownloadManagerTest {

    private lateinit var server: MockWebServer
    private lateinit var root: File
    private lateinit var storage: InMemoryModelStorage
    private lateinit var preferences: FakeModelPrefs
    private lateinit var networkGuard: FakeNetworkGuard
    private lateinit var manager: ModelDownloadManager

    private val sampleModel = CatalogModel(
        id = "test-model",
        title = "Test",
        description = "desc",
        group = ModelGroup.STT,
        source = ModelSource.Downloadable(
            defaultUrl = "http://placeholder",
            fileName = "model.bin",
            sha256 = null,
        ),
        approximateBytes = 1024,
    )

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        root = createTempDir(prefix = "vox-models-test")
        storage = InMemoryModelStorage(root)
        preferences = FakeModelPrefs()
        networkGuard = FakeNetworkGuard(metered = false)
        manager = ModelDownloadManager(
            storage = storage,
            preferences = preferences,
            networkGuard = networkGuard,
            client = OkHttpClient.Builder()
                .callTimeout(10, TimeUnit.SECONDS)
                .build(),
            ioDispatcher = Dispatchers.IO,
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
        root.deleteRecursively()
    }

    @Test
    fun download_streamsAndRenamesAtomically() = runBlocking {
        val payload = "hello-vox-model-bytes"
        server.enqueue(MockResponse().setBody(payload).setResponseCode(200))
        val model = sampleModel.copy(
            source = ModelSource.Downloadable(
                defaultUrl = server.url("/model.bin").toString(),
                fileName = "model.bin",
            ),
        )

        val result = manager.download(model)
        assertEquals(DownloadStartResult.Started, result)
        assertTrue(manager.stateFor(model.id) is ModelDownloadState.Downloaded)
        assertTrue(storage.isDownloaded(model.id, "model.bin"))
        assertEquals(payload, storage.targetFile(model.id, "model.bin").readText())
        assertFalse(storage.partFile(model.id, "model.bin").exists())
    }

    @Test
    fun wifiGuard_blocksMeteredWhenEnabled() = runBlocking {
        preferences.wifiOnly = true
        networkGuard.metered = true
        server.enqueue(MockResponse().setBody("x").setResponseCode(200))
        val model = sampleModel.copy(
            source = ModelSource.Downloadable(
                defaultUrl = server.url("/model.bin").toString(),
                fileName = "model.bin",
            ),
        )

        val result = manager.download(model)
        assertEquals(DownloadStartResult.BlockedByWifiGuard, result)
        assertEquals(0, server.requestCount)
        assertFalse(storage.isDownloaded(model.id, "model.bin"))
    }

    @Test
    fun wifiGuard_allowsMeteredWhenDisabled() = runBlocking {
        preferences.wifiOnly = false
        networkGuard.metered = true
        server.enqueue(MockResponse().setBody("ok").setResponseCode(200))
        val model = sampleModel.copy(
            source = ModelSource.Downloadable(
                defaultUrl = server.url("/model.bin").toString(),
                fileName = "model.bin",
            ),
        )

        val result = manager.download(model)
        assertEquals(DownloadStartResult.Started, result)
        assertTrue(storage.isDownloaded(model.id, "model.bin"))
    }

    @Test
    fun cancel_marksErrorAndLeavesNoFinalFile() = runBlocking {
        val huge = ByteArray(2 * 1024 * 1024) { 1 }
        server.enqueue(
            MockResponse()
                .setBody(Buffer().write(huge))
                .setResponseCode(200)
                .throttleBody(8 * 1024, 80, TimeUnit.MILLISECONDS),
        )
        val model = sampleModel.copy(
            source = ModelSource.Downloadable(
                defaultUrl = server.url("/slow.bin").toString(),
                fileName = "model.bin",
            ),
        )

        val deferred = async(Dispatchers.IO) { manager.download(model) }
        withTimeout(5_000) {
            while (manager.stateFor(model.id) !is ModelDownloadState.Downloading) {
                delay(20)
            }
        }
        manager.cancel(model.id)
        deferred.await()

        assertFalse(storage.isDownloaded(model.id, "model.bin"))
        assertTrue(manager.stateFor(model.id) is ModelDownloadState.Error)
    }

    @Test
    fun delete_removesFilesAndResetsSelection() = runBlocking {
        server.enqueue(MockResponse().setBody("data").setResponseCode(200))
        val model = sampleModel.copy(
            id = ModelCatalog.GIGA_AM_ID,
            group = ModelGroup.STT,
            source = ModelSource.Downloadable(
                defaultUrl = server.url("/model.bin").toString(),
                fileName = "model.bin",
            ),
        )
        manager.download(model)
        // On-device STT cannot be activated yet — select must refuse and keep Android STT.
        assertFalse(manager.select(model))
        assertEquals(ModelCatalog.SYSTEM_STT_ID, preferences.activeSttModelId)

        assertTrue(manager.delete(model))
        assertFalse(storage.isDownloaded(model.id, "model.bin"))
        assertEquals(ModelCatalog.SYSTEM_STT_ID, preferences.activeSttModelId)
        assertTrue(manager.stateFor(model.id) is ModelDownloadState.NotDownloaded)
    }

    @Test
    fun select_refusesWhisperUntilNativeRuntimeReady() {
        val whisper = ModelCatalog.find(ModelCatalog.WHISPER_SMALL_ID)!!
        assertFalse(manager.select(whisper))
        assertEquals(ModelCatalog.SYSTEM_STT_ID, preferences.activeSttModelId)
    }

    @Test
    fun select_allowsSystemAndroidStt() {
        val system = ModelCatalog.find(ModelCatalog.SYSTEM_STT_ID)!!
        assertTrue(manager.select(system))
        assertEquals(ModelCatalog.SYSTEM_STT_ID, preferences.activeSttModelId)
    }

    @Test
    fun sha256_mismatchFails() = runBlocking {
        val body = "abc"
        server.enqueue(MockResponse().setBody(body).setResponseCode(200))
        val model = sampleModel.copy(
            source = ModelSource.Downloadable(
                defaultUrl = server.url("/model.bin").toString(),
                fileName = "model.bin",
                sha256 = "deadbeef",
            ),
        )

        val result = manager.download(model)
        assertTrue(result is DownloadStartResult.Failed)
        assertTrue(manager.stateFor(model.id) is ModelDownloadState.Error)
        assertFalse(storage.isDownloaded(model.id, "model.bin"))
    }

    @Test
    fun sha256_matchSucceeds() = runBlocking {
        val body = "abc"
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(body.toByteArray())
            .joinToString("") { "%02x".format(it) }
        server.enqueue(MockResponse().setBody(body).setResponseCode(200))
        val model = sampleModel.copy(
            source = ModelSource.Downloadable(
                defaultUrl = server.url("/model.bin").toString(),
                fileName = "model.bin",
                sha256 = digest,
            ),
        )

        val result = manager.download(model)
        assertEquals(DownloadStartResult.Started, result)
        assertTrue(storage.isDownloaded(model.id, "model.bin"))
    }

    @Test
    fun gzipCompanionPack_decompressesBothFiles() = runBlocking {
        fun gzip(payload: String): ByteArray {
            val raw = java.io.ByteArrayOutputStream()
            java.util.zip.GZIPOutputStream(raw).use { it.write(payload.toByteArray()) }
            return raw.toByteArray()
        }
        val asrGz = gzip("asr-bytes")
        val vadGz = gzip("vad-bytes")
        val asrSha = MessageDigest.getInstance("SHA-256")
            .digest(asrGz)
            .joinToString("") { "%02x".format(it) }
        val vadSha = MessageDigest.getInstance("SHA-256")
            .digest(vadGz)
            .joinToString("") { "%02x".format(it) }
        server.enqueue(MockResponse().setBody(okio.Buffer().write(asrGz)).setResponseCode(200))
        server.enqueue(MockResponse().setBody(okio.Buffer().write(vadGz)).setResponseCode(200))

        val model = CatalogModel(
            id = "tinyasr-test",
            title = "TinyASR test",
            description = "pack",
            group = ModelGroup.STT,
            source = ModelSource.Downloadable(
                defaultUrl = server.url("/en-ru-uk.tzf.gz").toString(),
                fileName = "en-ru-uk.tzf",
                sha256 = asrSha,
                downloadFileName = "en-ru-uk.tzf.gz",
                expectedDownloadBytes = asrGz.size.toLong(),
                decompressGzip = true,
                companions = listOf(
                    ModelCompanionDownload(
                        url = server.url("/silero_vad.onnx.gz").toString(),
                        fileName = "silero_vad.onnx",
                        downloadFileName = "silero_vad.onnx.gz",
                        sha256 = vadSha,
                        expectedDownloadBytes = vadGz.size.toLong(),
                        decompressGzip = true,
                    ),
                ),
            ),
            approximateBytes = (asrGz.size + vadGz.size).toLong(),
        )

        val result = manager.download(model)
        assertEquals(DownloadStartResult.Started, result)
        assertTrue(manager.isPackDownloaded(model.id, model.source as ModelSource.Downloadable))
        assertEquals("asr-bytes", storage.targetFile(model.id, "en-ru-uk.tzf").readText())
        assertEquals("vad-bytes", storage.targetFile(model.id, "silero_vad.onnx").readText())
        assertFalse(storage.targetFile(model.id, "en-ru-uk.tzf.gz").exists())
    }

    @Test
    fun select_allowsTinyAsrWhenRuntimeAndPackReady() {
        TinyAsrNative.resetForTests(availableOverride = true)
        try {
            storage.targetFile(ModelCatalog.TINYASR_EN_RU_UK_ID, TinyAsrModelPack.ASR_FILE)
                .writeText("asr")
            storage.targetFile(ModelCatalog.TINYASR_EN_RU_UK_ID, TinyAsrModelPack.VAD_FILE)
                .writeText("vad")
            val tiny = ModelCatalog.find(ModelCatalog.TINYASR_EN_RU_UK_ID)!!
            assertTrue(manager.select(tiny))
            assertEquals(ModelCatalog.TINYASR_EN_RU_UK_ID, preferences.activeSttModelId)
        } finally {
            TinyAsrNative.resetForTests()
        }
    }

    @Test
    fun refreshStates_marksBuiltinDownloaded() {
        manager.refreshStates(listOf(ModelCatalog.find(ModelCatalog.SYSTEM_STT_ID)!!))
        assertTrue(manager.stateFor(ModelCatalog.SYSTEM_STT_ID) is ModelDownloadState.Downloaded)
    }

    private class FakeNetworkGuard(var metered: Boolean) : NetworkGuard {
        override fun isActiveNetworkMetered(): Boolean = metered
    }

    private class FakeModelPrefs : ModelPrefs {
        override var wifiOnly: Boolean = true
        override var activeSttModelId: String = ModelCatalog.SYSTEM_STT_ID
        override var activeLlmModelId: String? = null
        override var preferredRecognitionService: String = ""
        private val urls = mutableMapOf<String, String>()

        override fun customUrl(modelId: String): String? = urls[modelId]

        override fun setCustomUrl(modelId: String, url: String?) {
            if (url.isNullOrBlank()) urls.remove(modelId) else urls[modelId] = url.trim()
        }

        override fun resolveUrl(model: CatalogModel): String? {
            val source = model.source as? ModelSource.Downloadable ?: return null
            return customUrl(model.id)?.takeIf { it.isNotBlank() } ?: source.defaultUrl
        }
    }

    private class InMemoryModelStorage(
        private val root: File,
    ) : ModelStorage {
        override fun modelsRoot(): File = File(root, "models").also { it.mkdirs() }
        override fun modelDir(modelId: String): File = File(modelsRoot(), modelId).also { it.mkdirs() }
        override fun targetFile(modelId: String, fileName: String): File = File(modelDir(modelId), fileName)
        override fun partFile(modelId: String, fileName: String): File =
            File(modelDir(modelId), "$fileName${FileModelStorage.PART_SUFFIX}")

        override fun isDownloaded(modelId: String, fileName: String): Boolean {
            val file = targetFile(modelId, fileName)
            return file.isFile && file.length() > 0L
        }

        override fun deleteModel(modelId: String): Boolean {
            val dir = File(modelsRoot(), modelId)
            if (!dir.exists()) return true
            return dir.deleteRecursively()
        }

        override fun freeBytes(): Long = 10L * 1024 * 1024 * 1024
        override fun usedByVoxModelsBytes(): Long =
            modelsRoot().walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }
}
