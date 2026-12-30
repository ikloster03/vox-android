package ru.vox.assistant.data.ondevice

import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class OnDeviceDownloadHttpTest {

    private lateinit var origin: MockWebServer
    private lateinit var cdn: MockWebServer

    @Before
    fun setUp() {
        origin = MockWebServer()
        cdn = MockWebServer()
        origin.start()
        cdn.start()
    }

    @After
    fun tearDown() {
        origin.shutdown()
        cdn.shutdown()
    }

    @Test
    fun authorizationHeader_onlyForHuggingFaceWhenTokenSet() {
        val hf = "https://huggingface.co/litert-community/Qwen2.5-0.5B-Instruct/resolve/main/x.task"
        val header = OnDeviceDownloadHttp.authorizationHeader(hf, "hf_secret")
        assertEquals("Authorization" to "Bearer hf_secret", header)

        assertNull(
            OnDeviceDownloadHttp.authorizationHeader(
                "https://us.aws.cdn.hf.co/litert-community/x.task",
                "hf_secret",
            ),
        )
        assertNull(OnDeviceDownloadHttp.authorizationHeader(hf, "  "))
        assertNull(OnDeviceDownloadHttp.authorizationHeader(hf, ""))
    }

    @Test
    fun gatedAuthMessages_areLocalized() {
        assertEquals(
            "Requires a Hugging Face token and accepted model license (HTTP 401)",
            OnDeviceDownloadHttp.gatedAuthRequiredMessage(401, isRu = false),
        )
        assertEquals(
            "Нужен токен Hugging Face и принятие лицензии модели (HTTP 401)",
            OnDeviceDownloadHttp.gatedAuthRequiredMessage(401, isRu = true),
        )
        assertEquals(
            "Requires a Hugging Face token and accepted model license (HTTP 403)",
            OnDeviceDownloadHttp.httpErrorMessage(403, isRu = false),
        )
        assertEquals(
            "Нужен токен Hugging Face и принятие лицензии модели (HTTP 403)",
            OnDeviceDownloadHttp.httpErrorMessage(403, isRu = true),
        )
    }

    @Test
    fun okHttp_stripsAuthorizationOnCrossHostRedirect() {
        cdn.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Length", "11")
                .setBody("model-bytes"),
        )
        origin.enqueue(
            MockResponse()
                .setResponseCode(302)
                .setHeader("Location", cdn.url("/cdn/model.task").toString()),
        )

        val client = OkHttpClient.Builder()
            .followRedirects(true)
            .callTimeout(10, TimeUnit.SECONDS)
            .build()
        val request = Request.Builder()
            .url(origin.url("/resolve/main/model.task"))
            .header("Authorization", "Bearer hf_should_not_leak")
            .get()
            .build()

        client.newCall(request).execute().use { response ->
            assertTrue(response.isSuccessful)
            assertEquals("model-bytes", response.body!!.string())
        }

        val first: RecordedRequest = origin.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("Bearer hf_should_not_leak", first.getHeader("Authorization"))

        val second: RecordedRequest = cdn.takeRequest(2, TimeUnit.SECONDS)!!
        assertNull(
            "OkHttp must strip Authorization on cross-host 302",
            second.getHeader("Authorization"),
        )
    }

    @Test
    fun buildGetRequest_omitsAuthForNonHuggingFaceHosts() {
        val request = OnDeviceDownloadHttp.buildGetRequest(
            url = origin.url("/file.task").toString(),
            token = "hf_secret",
        )
        assertNull(request.header("Authorization"))
        assertFalse(OnDeviceDownloadHttp.isHuggingFaceUrl(origin.url("/file.task").toString()))
        assertTrue(
            OnDeviceDownloadHttp.isHuggingFaceUrl(
                "https://huggingface.co/litert-community/x/resolve/main/y.task",
            ),
        )
        assertNotNull(
            OnDeviceDownloadHttp.authorizationHeader(
                "https://huggingface.co/x",
                "tok",
            ),
        )
    }
}
