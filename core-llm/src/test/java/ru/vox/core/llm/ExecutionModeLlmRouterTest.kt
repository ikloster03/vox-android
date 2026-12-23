package ru.vox.core.llm

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExecutionModeLlmRouterTest {

    @Test
    fun cloudOnly_neverCallsLocal() = runBlocking {
        val cloud = FakeProvider("cloud", LlmResult.Failure("timeout", isNetworkError = true))
        val local = FakeProvider("local", LlmResult.Success(sampleResponse("local")))
        val router = ExecutionModeLlmRouter(
            mode = LlmExecutionMode.CLOUD_ONLY,
            cloud = cloud,
            local = local,
        )
        val result = router.complete(sampleRequest())
        assertTrue(result is LlmResult.Failure)
        assertEquals(1, cloud.calls)
        assertEquals(0, local.calls)
    }

    @Test
    fun localOnly_skipsCloud() = runBlocking {
        val cloud = FakeProvider("cloud", LlmResult.Success(sampleResponse("cloud")))
        val local = FakeProvider("local", LlmResult.Success(sampleResponse("local")))
        val router = ExecutionModeLlmRouter(
            mode = LlmExecutionMode.LOCAL_ONLY,
            cloud = cloud,
            local = local,
        )
        val result = router.complete(sampleRequest())
        assertTrue(result is LlmResult.Success)
        assertEquals("local", (result as LlmResult.Success).response.message.content)
        assertEquals(0, cloud.calls)
        assertEquals(1, local.calls)
    }

    @Test
    fun hybrid_fallsBackOnNetworkError() = runBlocking {
        val cloud = FakeProvider("cloud", LlmResult.Failure("timeout", isNetworkError = true))
        val local = FakeProvider("local", LlmResult.Success(sampleResponse("offline")))
        val router = ExecutionModeLlmRouter(
            mode = LlmExecutionMode.HYBRID_FALLBACK,
            cloud = cloud,
            local = local,
        )
        val result = router.complete(sampleRequest())
        assertEquals("offline", (result as LlmResult.Success).response.message.content)
        assertEquals(1, local.calls)
    }

    @Test
    fun hybrid_usesLocalWhenOffline() = runBlocking {
        val cloud = FakeProvider("cloud", LlmResult.Success(sampleResponse("cloud")))
        val local = FakeProvider("local", LlmResult.Success(sampleResponse("local")))
        val router = ExecutionModeLlmRouter(
            mode = LlmExecutionMode.HYBRID_FALLBACK,
            cloud = cloud,
            local = local,
            networkAvailable = { false },
        )
        val result = router.complete(sampleRequest())
        assertEquals("local", (result as LlmResult.Success).response.message.content)
        assertEquals(0, cloud.calls)
    }

    @Test
    fun localOnly_propagatesMissingModelFailure() = runBlocking {
        val cloud = FakeProvider("cloud", LlmResult.Success(sampleResponse("cloud")))
        val local = FakeProvider(
            "local",
            LlmResult.Failure(
                "Local model is not downloaded or selected. Open Settings → On-device LLM",
            ),
        )
        val router = ExecutionModeLlmRouter(
            mode = LlmExecutionMode.LOCAL_ONLY,
            cloud = cloud,
            local = local,
        )
        val result = router.complete(sampleRequest())
        assertTrue(result is LlmResult.Failure)
        assertTrue((result as LlmResult.Failure).message.contains("On-device LLM"))
        assertEquals(0, cloud.calls)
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
