package ru.vox.core.llm

/**
 * Routes chat completions to a primary (usually cloud) provider and
 * automatically falls back to a local/offline provider on network failure
 * or when [offlineFallbackEnabled] is true and the primary fails.
 */
class FallbackLlmRouter(
    private val primary: LlmProvider,
    private val fallback: LlmProvider,
    private val offlineFallbackEnabled: Boolean = true,
    private val networkAvailable: () -> Boolean = { true },
) : LlmProvider {

    override val id: String = "fallback-router(${primary.id}->${fallback.id})"

    override suspend fun complete(request: LlmRequest): LlmResult {
        if (!networkAvailable() && offlineFallbackEnabled) {
            return fallback.complete(request)
        }

        val primaryResult = primary.complete(request)
        if (primaryResult is LlmResult.Success) {
            return primaryResult
        }

        val failure = primaryResult as LlmResult.Failure
        val shouldFallback = offlineFallbackEnabled &&
            (failure.isNetworkError || !networkAvailable())

        if (!shouldFallback) {
            return failure
        }

        return when (val secondary = fallback.complete(request)) {
            is LlmResult.Success -> secondary
            is LlmResult.Failure -> LlmResult.Failure(
                message = "Primary (${primary.id}): ${failure.message}; " +
                    "Fallback (${fallback.id}): ${secondary.message}",
                cause = secondary.cause ?: failure.cause,
                isNetworkError = failure.isNetworkError && secondary.isNetworkError,
            )
        }
    }
}
