package ru.vox.core.llm

/**
 * Legacy placeholder kept for tests. Production wiring uses [OnDeviceLlmProvider].
 */
class LocalLlmStubProvider(
    override val id: String = "local-stub",
    private val missingModelMessage: String =
        "Local model is not downloaded or selected. Open Settings → On-device LLM to download or import a model.",
) : LocalLlmProvider {

    @Volatile
    override var isReady: Boolean = false
        private set

    override suspend fun warmUp(): Boolean {
        isReady = false
        return false
    }

    override suspend fun complete(request: LlmRequest): LlmResult {
        return LlmResult.Failure(
            message = missingModelMessage,
            isNetworkError = false,
        )
    }
}
