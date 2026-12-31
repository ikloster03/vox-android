package ru.vox.assistant.data.models

import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.Random
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import okio.ForwardingSource
import okio.buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ru.vox.core.audio.tinyasr.TinyAsrModelHolder

class TinyAsrPackDownloadTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val server = MockWebServer()
    private val holder = TinyAsrModelHolder(TestTinyAsrBackend(), 1)
    private val prefs = TestModelPrefs()
    private var metered = false
    private lateinit var storage: TestModelStorage

    private val asrRaw = ByteArray(200_000).also { Random(1).nextBytes(it) }
    private val vadRaw = "vad-bytes".toByteArray()
    private val asrGz = gzip(asrRaw)
    private val vadGz = gzip(vadRaw)

    @Before
    fun setUp() {
        server.start()
        storage = TestModelStorage(tmp.root)
    }

    @After
    fun tearDown() = server.shutdown()

    private fun gzip(raw: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(raw) }
        return out.toByteArray()
    }

    private fun entry(name: String, raw: ByteArray, gz: ByteArray) = GzipModelFile(
        url = server.url("/$name.gz").toString(),
        fileName = name,
        downloadBytes = gz.size.toLong(),
        sha256 = MessageDigest.getInstance("SHA-256").digest(gz).joinToString("") { "%02x".format(it) },
        unpackedBytes = raw.size.toLong(),
    )

    private fun model(vararg files: GzipModelFile) = CatalogModel(
        id = TinyAsrModelPack.MODEL_ID,
        title = "TinyASR",
        description = "",
        group = ModelGroup.STT,
        source = ModelSource.Downloadable(files[0].url, files[0].fileName, gzipPack = files.toList()),
        approximateBytes = files.sumOf { it.downloadBytes },
    )

    private val asr get() = entry("asr.tzf", asrRaw, asrGz)
    private val vad get() = entry("vad.onnx", vadRaw, vadGz)

    private fun manager(client: OkHttpClient = OkHttpClient()) = ModelDownloadManager(
        storage = storage,
        preferences = prefs,
        networkGuard = object : NetworkGuard {
            override fun isActiveNetworkMetered() = metered
        },
        client = client,
        ioDispatcher = Dispatchers.IO,
        tinyAsr = holder,
    )

    /** Serves [asrGz] and runs [onSecondRead] in the middle of the body. */
    private fun interruptingClient(onSecondRead: () -> Unit) = OkHttpClient.Builder()
        .addInterceptor { chain ->
            var reads = 0
            val source = object : ForwardingSource(Buffer().write(asrGz)) {
                override fun read(sink: Buffer, byteCount: Long): Long {
                    if (++reads == 12) onSecondRead()
                    return super.read(sink, minOf(byteCount, 8_192L))
                }
            }
            Response.Builder()
                .request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(source.buffer().asResponseBody(null, asrGz.size.toLong()))
                .build()
        }
        .build()

    private fun serve(bytes: ByteArray) = server.enqueue(MockResponse().setBody(Buffer().write(bytes)))

    private fun leftFiles() = storage.modelDir(TinyAsrModelPack.MODEL_ID).list().orEmpty().sorted()

    private fun assertFailedClean(manager: ModelDownloadManager, kind: ModelDownloadErrorKind) {
        val state = manager.stateFor(TinyAsrModelPack.MODEL_ID)
        assertEquals(state.toString(), kind, (state as ModelDownloadState.Error).kind)
        assertEquals(emptyList<String>(), leftFiles())
    }

    @Test
    fun downloadsVerifiesAndUnpacksPackThenDeletes() = runBlocking {
        serve(asrGz)
        serve(vadGz)
        val manager = manager()
        val model = model(asr, vad)

        assertEquals(DownloadStartResult.Started, manager.download(model))
        assertEquals(ModelDownloadState.Downloaded, manager.stateFor(model.id))
        assertEquals(listOf("asr.tzf", "vad.onnx"), leftFiles())
        assertTrue(asrRaw.contentEquals(storage.targetFile(model.id, "asr.tzf").readBytes()))
        assertEquals(DownloadStartResult.AlreadyDownloaded, manager.download(model))
        manager.refreshStates(listOf(model))
        assertEquals(ModelDownloadState.Downloaded, manager.stateFor(model.id))

        assertTrue(manager.delete(model))
        assertEquals(ModelDownloadState.NotDownloaded, manager.stateFor(model.id))
        assertEquals(emptyList<String>(), leftFiles())
    }

    @Test
    fun selectsTinyAsrAndDeleteUnloadsIt() {
        val manager = manager()
        val real = ModelCatalog.find(TinyAsrModelPack.MODEL_ID)!!
        assertFalse(manager.select(real))
        storage.writeTinyAsrPack()
        assertTrue(manager.select(real))
        assertEquals(real.id, prefs.activeSttModelId)

        holder.acquire(TinyAsrModelPack.modelFiles(storage)).close()
        assertTrue(holder.isLoaded)
        assertTrue(manager.delete(real))
        assertFalse(holder.isLoaded)
        assertEquals(ModelCatalog.SYSTEM_STT_ID, prefs.activeSttModelId)
    }

    @Test
    fun cancelMidStreamShowsProgressAndCleansUp() = runBlocking {
        lateinit var manager: ModelDownloadManager
        var seen: ModelDownloadState? = null
        manager = manager(interruptingClient {
            seen = manager.stateFor(TinyAsrModelPack.MODEL_ID)
            manager.cancel(TinyAsrModelPack.MODEL_ID)
        })
        assertTrue(manager.download(model(asr, vad)) is DownloadStartResult.Failed)
        val progress = seen as ModelDownloadState.Downloading
        assertTrue(progress.bytesDownloaded > 0)
        assertEquals((asrGz.size + vadGz.size).toLong(), progress.totalBytes)
        assertFailedClean(manager, ModelDownloadErrorKind.CANCELLED)
    }

    @Test
    fun deleteMidStreamStaysNotDownloaded() = runBlocking {
        val model = model(asr, vad)
        lateinit var manager: ModelDownloadManager
        manager = manager(interruptingClient { manager.delete(model) })
        manager.download(model)
        assertEquals(ModelDownloadState.NotDownloaded, manager.stateFor(model.id))
        assertEquals(emptyList<String>(), leftFiles())
    }

    @Test
    fun checksumMismatchInSecondFileInstallsNothing() = runBlocking {
        serve(asrGz)
        serve(vadGz)
        val manager = manager()
        manager.download(model(asr, vad.copy(sha256 = "00")))
        assertFailedClean(manager, ModelDownloadErrorKind.INTEGRITY)
    }

    @Test
    fun sizeMismatchIsRejected() = runBlocking {
        val manager = manager()
        for (delta in listOf(-1L, 1L)) {
            serve(vadGz)
            manager.download(model(vad.copy(downloadBytes = vadGz.size + delta)))
            assertFailedClean(manager, ModelDownloadErrorKind.INTEGRITY)

            serve(vadGz)
            manager.download(model(vad.copy(unpackedBytes = vadRaw.size + delta)))
            assertFailedClean(manager, ModelDownloadErrorKind.INTEGRITY)
        }
    }

    @Test
    fun httpErrorCanBeRetried() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(503))
        serve(vadGz)
        val manager = manager()
        manager.download(model(vad))
        assertFailedClean(manager, ModelDownloadErrorKind.HTTP)
        assertEquals(DownloadStartResult.Started, manager.download(model(vad)))
    }

    @Test
    fun wifiGuardApplies() = runBlocking {
        metered = true
        assertEquals(DownloadStartResult.BlockedByWifiGuard, manager().download(model(vad)))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun catalogPinsVerifiedHuggingFaceFiles() {
        val source = ModelCatalog.find(TinyAsrModelPack.MODEL_ID)!!.source as ModelSource.Downloadable
        assertEquals(listOf("en-ru-uk.tzf", "silero_vad.onnx"), source.gzipPack.map { it.fileName })
        for (file in source.gzipPack) {
            assertTrue(
                file.url,
                file.url.startsWith("https://huggingface.co/TelegramMessenger/TinyASR/resolve/") &&
                    file.url.endsWith("/models/${file.fileName}.gz"),
            )
            assertEquals(64, file.sha256.length)
        }
    }
}
