package ru.vox.core.llm

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class VisionLlmClientTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun client(): VisionLlmClient = VisionLlmClient(
        config = LlmConfig(
            baseUrl = server.url("/v1").toString().trimEnd('/'),
            model = "vision-test-model",
            apiKey = "test-key",
        ),
    )

    @Test
    fun analyze_formatsTextAndImageUrlDetailLow() = runBlocking {
        server.enqueue(
            MockResponse()
                .setBody("""{"choices":[{"message":{"role":"assistant","content":"ok"}}]}""")
                .setResponseCode(200),
        )
        val jpeg = "QUJDREVGR0g=" // tiny dummy; not a real screenshot
        val result = client().analyze(
            question = "Где кнопка Войти?",
            jpegBase64 = jpeg,
            width = 1080,
            height = 2400,
        )
        assertTrue(result is VisionLlmClient.Result.Success)

        val recorded = server.takeRequest()
        assertEquals("Bearer test-key", recorded.getHeader("Authorization"))
        val body = recorded.body.readUtf8()
        val root = Json.parseToJsonElement(body).jsonObject
        assertEquals("vision-test-model", root["model"]!!.jsonPrimitive.content)
        val content = root["messages"]!!.jsonArray[0].jsonObject["content"]!!.jsonArray
        assertEquals(2, content.size)
        val textPart = content[0].jsonObject
        val imagePart = content[1].jsonObject
        assertEquals("text", textPart["type"]!!.jsonPrimitive.content)
        assertEquals("image_url", imagePart["type"]!!.jsonPrimitive.content)
        val prompt = textPart["text"]!!.jsonPrimitive.content
        assertTrue(prompt.contains("Где кнопка Войти?"))
        assertTrue(prompt.contains("Screen size: 1080x2400 pixels"))
        val imageUrl = imagePart["image_url"]!!.jsonObject
        assertEquals("low", imageUrl["detail"]!!.jsonPrimitive.content)
        val url = imageUrl["url"]!!.jsonPrimitive.content
        assertTrue(
            "image_url must be a JPEG data URL",
            url.startsWith("data:image/jpeg;base64,"),
        )
        assertTrue(url.endsWith(jpeg))
        assertFalse(body.contains("\"tools\""))
    }

    @Test
    fun analyze_parsesAssistantTextContent() = runBlocking {
        server.enqueue(
            MockResponse()
                .setBody(
                    """{"choices":[{"message":{"role":"assistant","content":"Кнопка Войти около (540, 1800)"}}]}""",
                )
                .setResponseCode(200),
        )
        val result = client().analyze(
            question = "что на экране?",
            jpegBase64 = "AAAA",
            width = 100,
            height = 200,
        )
        assertTrue(result is VisionLlmClient.Result.Success)
        val success = result as VisionLlmClient.Result.Success
        assertEquals("Кнопка Войти около (540, 1800)", success.analysisText)
        assertTrue(success.latencyMs >= 0L)
    }

    @Test
    fun analyze_http400VisionUnsupported() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(400)
                .setBody(
                    """{"error":{"message":"This model does not support image_url / vision content"}}""",
                ),
        )
        val result = client().analyze("q", "AAAA", 10, 10)
        assertTrue(result is VisionLlmClient.Result.Failure)
        val failure = result as VisionLlmClient.Result.Failure
        assertEquals(VisionLlmClient.CODE_VISION_UNSUPPORTED, failure.code)
        assertEquals(400, failure.httpStatus)
        assertTrue(failure.message.contains("Модель не поддерживает изображения"))
        assertTrue(failure.message.contains("Vision-фоллбэк"))
    }

    @Test
    fun analyze_http422VisionUnsupported() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(422)
                .setBody("""{"error":"multimodal content is unsupported for this model"}"""),
        )
        val result = client().analyze("q", "AAAA", 10, 10)
        assertTrue(result is VisionLlmClient.Result.Failure)
        val failure = result as VisionLlmClient.Result.Failure
        assertEquals(VisionLlmClient.CODE_VISION_UNSUPPORTED, failure.code)
        assertEquals(422, failure.httpStatus)
        assertEquals(VisionLlmClient.VISION_UNSUPPORTED_MESSAGE, failure.message)
    }

    @Test
    fun analyze_http400WithoutVisionHintIsGenericFailure() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(400)
                .setBody("""{"error":"model not found"}"""),
        )
        val result = client().analyze("q", "AAAA", 10, 10)
        assertTrue(result is VisionLlmClient.Result.Failure)
        val failure = result as VisionLlmClient.Result.Failure
        assertEquals(400, failure.httpStatus)
        assertTrue(failure.code != VisionLlmClient.CODE_VISION_UNSUPPORTED)
    }
}
