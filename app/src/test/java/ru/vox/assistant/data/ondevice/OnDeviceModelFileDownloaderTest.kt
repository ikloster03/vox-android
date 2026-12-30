package ru.vox.assistant.data.ondevice

import java.io.File
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OnDeviceModelFileDownloaderTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var origin: MockWebServer
    private lateinit var cdn: MockWebServer
    private lateinit var downloader: OnDeviceModelFileDownloader

    @Before
    fun setUp() {
        origin = MockWebServer()
        cdn = MockWebServer()
        origin.start()
        cdn.start()
        downloader = OnDeviceModelFileDownloader(
            OkHttpClient.Builder()
                .followRedirects(true)
                .callTimeout(10, TimeUnit.SECONDS)
                .build(),
        )
    }

    @After
    fun tearDown() {
        origin.shutdown()
        cdn.shutdown()
    }

    @Test
    fun download_follows302AndReportsProgressFromFinalContentLength() {
        val payload = "abcdefghijk"
        cdn.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Length", payload.length.toString())
                .setBody(payload),
        )
        origin.enqueue(
            MockResponse()
                .setResponseCode(302)
                .setHeader("Location", cdn.url("/cdn/model.task").toString()),
        )

        val part = tmp.newFile("model.task.part")
        val target = File(tmp.root, "model.task")
        val progresses = mutableListOf<OnDeviceModelFileDownloader.Progress>()

        val result = downloader.download(
            url = origin.url("/resolve/main/model.task").toString(),
            token = "",
            part = part,
            target = target,
            onProgress = { progresses.add(it) },
        )

        assertTrue(result.ok)
        assertEquals(payload, target.readText())
        assertFalse(part.exists())
        assertTrue(progresses.isNotEmpty())
        assertEquals(payload.length.toLong(), progresses.last().totalBytes)
        assertEquals(payload.length.toLong(), progresses.last().bytesDownloaded)
        assertNull(origin.takeRequest().getHeader("Authorization"))
        assertNull(cdn.takeRequest().getHeader("Authorization"))
    }

    @Test
    fun download_maps401ToLocalizedGatedMessage() {
        origin.enqueue(MockResponse().setResponseCode(401).setBody("gated"))
        val part = tmp.newFile("gated.task.part")
        val target = File(tmp.root, "gated.task")

        val result = downloader.download(
            url = origin.url("/gated.task").toString(),
            token = "",
            part = part,
            target = target,
            mapHttpError = { code ->
                OnDeviceDownloadHttp.httpErrorMessage(code, isRu = true)
            },
        )

        assertFalse(result.ok)
        assertEquals(
            "Нужен токен Hugging Face и принятие лицензии модели (HTTP 401)",
            result.message,
        )
        assertFalse(target.exists())
    }

    @Test
    fun download_maps403InEnglish() {
        origin.enqueue(MockResponse().setResponseCode(403).setBody("forbidden"))
        val part = tmp.newFile("gated.task.part")
        val target = File(tmp.root, "gated.task")

        val result = downloader.download(
            url = origin.url("/gated.task").toString(),
            token = "unused-on-localhost",
            part = part,
            target = target,
            mapHttpError = { code ->
                OnDeviceDownloadHttp.httpErrorMessage(code, isRu = false)
            },
        )

        assertFalse(result.ok)
        assertEquals(
            "Requires a Hugging Face token and accepted model license (HTTP 403)",
            result.message,
        )
        // localhost is not huggingface.co → Authorization must be omitted
        assertNull(origin.takeRequest().getHeader("Authorization"))
    }

    @Test
    fun download_streamsLargeBodyWithContentLength() {
        val bytes = ByteArray(256 * 1024) { (it % 251).toByte() }
        val buffer = Buffer().write(bytes)
        origin.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Length", bytes.size.toString())
                .setBody(buffer),
        )
        val part = tmp.newFile("big.task.part")
        val target = File(tmp.root, "big.task")
        var lastTotal: Long? = null

        val result = downloader.download(
            url = origin.url("/big.task").toString(),
            token = "",
            part = part,
            target = target,
            onProgress = { lastTotal = it.totalBytes },
        )

        assertTrue(result.ok)
        assertEquals(bytes.size.toLong(), target.length())
        assertEquals(bytes.size.toLong(), lastTotal)
    }
}
