package ru.vox.core.llm

/**
 * Native-SDK-agnostic on-device inference contract.
 * Implementations (MediaPipe, LiteRT-LM, …) live at the app edge so unit tests
 * can fake the engine without loading AARs.
 */
interface OnDeviceLlmEngine {
    val engineId: String

    val isLoaded: Boolean

    /** Absolute path of the model currently loaded, or null. */
    val loadedModelPath: String?

    /** Last failure message (init/generate), cleared on successful generate. */
    val lastError: String?

    /** Last successful generate latency in milliseconds, if any. */
    val lastLatencyMs: Long?

    /**
     * Loads [modelPath] if different from the currently loaded model.
     * @return true when ready to generate
     */
    suspend fun ensureLoaded(modelPath: String, options: OnDeviceGenerateOptions): Boolean

    /**
     * Generates a completion for [prompt]. Cancels any in-flight generation first.
     */
    suspend fun generate(prompt: String, options: OnDeviceGenerateOptions): OnDeviceGenerateResult

    /** Best-effort cancel of the active generation. */
    fun cancel()

    /** Releases native resources. Safe to call multiple times. */
    suspend fun unload()
}

data class OnDeviceGenerateOptions(
    val maxTokens: Int = DEFAULT_MAX_TOKENS,
    val temperature: Float = DEFAULT_TEMPERATURE,
    val topK: Int = DEFAULT_TOP_K,
) {
    companion object {
        const val DEFAULT_MAX_TOKENS = 512
        const val DEFAULT_TEMPERATURE = 0.2f
        const val DEFAULT_TOP_K = 40

        /**
         * @param contextLimit optional model KV-cache / context upper bound (e.g. 1280).
         * When set, [maxTokens] is clamped to `min(configured, contextLimit, 4096)`.
         */
        fun sanitized(
            maxTokens: Int = DEFAULT_MAX_TOKENS,
            temperature: Float = DEFAULT_TEMPERATURE,
            topK: Int = DEFAULT_TOP_K,
            contextLimit: Int? = null,
        ): OnDeviceGenerateOptions {
            val upper = (contextLimit ?: 4096).coerceIn(64, 4096)
            return OnDeviceGenerateOptions(
                maxTokens = maxTokens.coerceIn(64, upper),
                temperature = temperature.coerceIn(0f, 2f),
                topK = topK.coerceIn(1, 128),
            )
        }
    }
}

sealed class OnDeviceGenerateResult {
    data class Success(val text: String, val latencyMs: Long) : OnDeviceGenerateResult()
    data class Failure(
        val message: String,
        val isOutOfMemory: Boolean = false,
        val cause: Throwable? = null,
    ) : OnDeviceGenerateResult()
}
