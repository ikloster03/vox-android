package ru.vox.core.llm

/**
 * Routes completions according to [LlmExecutionMode]:
 * - [LlmExecutionMode.CLOUD_ONLY] — primary only
 * - [LlmExecutionMode.LOCAL_ONLY] — local only
 * - [LlmExecutionMode.HYBRID_FALLBACK] — primary, then local on network/offline failure
 */
class ExecutionModeLlmRouter(
    private val mode: LlmExecutionMode,
    private val cloud: LlmProvider,
    private val local: LlmProvider,
    private val networkAvailable: () -> Boolean = { true },
) : LlmProvider {

    override val id: String = "execution-router(${mode.name.lowercase()};${cloud.id}->${local.id})"

    override suspend fun complete(request: LlmRequest): LlmResult {
        return when (mode) {
            LlmExecutionMode.LOCAL_ONLY -> local.complete(request)
            LlmExecutionMode.CLOUD_ONLY -> cloud.complete(request)
            LlmExecutionMode.HYBRID_FALLBACK -> hybrid(request)
        }
    }

    private suspend fun hybrid(request: LlmRequest): LlmResult {
        if (!networkAvailable()) {
            return local.complete(request)
        }
        val primaryResult = cloud.complete(request)
        if (primaryResult is LlmResult.Success) {
            return primaryResult
        }
        val failure = primaryResult as LlmResult.Failure
        val shouldFallback = failure.isNetworkError || !networkAvailable()
        if (!shouldFallback) {
            return failure
        }
        return when (val secondary = local.complete(request)) {
            is LlmResult.Success -> secondary
            is LlmResult.Failure -> LlmResult.Failure(
                message = "Primary (${cloud.id}): ${failure.message}; " +
                    "Fallback (${local.id}): ${secondary.message}",
                cause = secondary.cause ?: failure.cause,
                isNetworkError = failure.isNetworkError && secondary.isNetworkError,
            )
        }
    }
}
