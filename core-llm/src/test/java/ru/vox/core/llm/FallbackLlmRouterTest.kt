package ru.vox.core.llm

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FallbackLlmRouterTest {

    @Test
    fun usesPrimaryWhenSuccessful() = runBlocking {
        val primary = FakeProvider("cloud", LlmResult.Success(sampleResponse("ok")))
        val fallback = FakeProvider("local", LlmResult.Success(sampleResponse("local")))
        val router = FallbackLlmRouter(primary, fallback)

        val result = router.complete(sampleRequest())
        assertTrue(result is LlmResult.Success)
        assertEquals("ok", (result as LlmResult.Success).response.message.content)
        assertEquals(1, primary.calls)
        assertEquals(0, fallback.calls)
    }

    @Test
    fun fallsBackOnNetworkError() = runBlocking {
        val primary = FakeProvider(
            "cloud",
            LlmResult.Failure("timeout", isNetworkError = true),
        )
        val fallback = FakeProvider("local", LlmResult.Success(sampleResponse("offline")))
        val router = FallbackLlmRouter(primary, fallback, offlineFallbackEnabled = true)

        val result = router.complete(sampleRequest())
        assertTrue(result is LlmResult.Success)
        assertEquals("offline", (result as LlmResult.Success).response.message.content)
        assertEquals(1, fallback.calls)
    }

    @Test
    fun skipsPrimaryWhenNetworkUnavailable() = runBlocking {
        val primary = FakeProvider("cloud", LlmResult.Success(sampleResponse("cloud")))
        val fallback = FakeProvider("local", LlmResult.Success(sampleResponse("local")))
        val router = FallbackLlmRouter(
            primary = primary,
            fallback = fallback,
            offlineFallbackEnabled = true,
            networkAvailable = { false },
        )

        val result = router.complete(sampleRequest())
        assertTrue(result is LlmResult.Success)
        assertEquals("local", (result as LlmResult.Success).response.message.content)
        assertEquals(0, primary.calls)
        assertEquals(1, fallback.calls)
    }

    @Test
    fun doesNotFallbackWhenDisabled() = runBlocking {
        val primary = FakeProvider(
            "cloud",
            LlmResult.Failure("timeout", isNetworkError = true),
        )
        val fallback = FakeProvider("local", LlmResult.Success(sampleResponse("local")))
        val router = FallbackLlmRouter(primary, fallback, offlineFallbackEnabled = false)

        val result = router.complete(sampleRequest())
        assertTrue(result is LlmResult.Failure)
        assertEquals(0, fallback.calls)
    }

    private fun sampleRequest() = LlmRequest(
        messages = listOf(ChatMessage(role = "user", content = "тест")),
    )

    private fun sampleResponse(content: String) = LlmResponse(
        message = ChatMessage(role = "assistant", content = content),
    )

    private class FakeProvider(
        override val id: String,
        private val result: LlmResult,
    ) : LlmProvider {
        var calls: Int = 0
            private set

        override suspend fun complete(request: LlmRequest): LlmResult {
            calls += 1
            return result
        }
    }
}
