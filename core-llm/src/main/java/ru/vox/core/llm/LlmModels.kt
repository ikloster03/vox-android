package ru.vox.core.llm

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** Active cloud LLM backend selected by the user. */
@Serializable
enum class LlmProviderKind {
    LOCAL,
    DEEPSEEK,
    CUSTOM_OPENAI,
}

/**
 * Where completions run: cloud only, on-device only, or cloud with on-device fallback.
 */
@Serializable
enum class LlmExecutionMode {
    CLOUD_ONLY,
    LOCAL_ONLY,
    HYBRID_FALLBACK,
}

@Serializable
data class LlmConfig(
    val kind: LlmProviderKind = LlmProviderKind.DEEPSEEK,
    val baseUrl: String = DEFAULT_DEEPSEEK_BASE_URL,
    val model: String = DEFAULT_DEEPSEEK_MODEL,
    val apiKey: String = "",
    val extraHeaders: Map<String, String> = emptyMap(),
    val offlineFallbackEnabled: Boolean = true,
    val executionMode: LlmExecutionMode = LlmExecutionMode.HYBRID_FALLBACK,
    val localMaxTokens: Int = OnDeviceGenerateOptions.DEFAULT_MAX_TOKENS,
    val localTemperature: Double = OnDeviceGenerateOptions.DEFAULT_TEMPERATURE.toDouble(),
    val temperature: Double = 0.2,
    val timeoutMs: Long = 60_000L,
) {
    companion object {
        const val DEFAULT_DEEPSEEK_BASE_URL = "https://api.deepseek.com/v1"
        const val DEFAULT_DEEPSEEK_MODEL = "deepseek-chat"

        fun normalize(config: LlmConfig): LlmConfig {
            val trimmedBase = config.baseUrl.trim().trimEnd('/')
            val withV1 = when {
                trimmedBase.isEmpty() -> DEFAULT_DEEPSEEK_BASE_URL
                trimmedBase.endsWith("/v1") -> trimmedBase
                else -> "$trimmedBase/v1"
            }
            val model = config.model.trim().ifEmpty { DEFAULT_DEEPSEEK_MODEL }
            val mode = resolveExecutionMode(config)
            val offlineFallback = mode == LlmExecutionMode.HYBRID_FALLBACK
            val localOpts = OnDeviceGenerateOptions.sanitized(
                maxTokens = config.localMaxTokens,
                temperature = config.localTemperature.toFloat(),
            )
            return config.copy(
                baseUrl = withV1,
                model = model,
                apiKey = config.apiKey.trim(),
                extraHeaders = config.extraHeaders
                    .mapKeys { it.key.trim() }
                    .mapValues { it.value.trim() }
                    .filterKeys { it.isNotEmpty() },
                executionMode = mode,
                offlineFallbackEnabled = offlineFallback,
                localMaxTokens = localOpts.maxTokens,
                localTemperature = localOpts.temperature.toDouble(),
            )
        }

        /**
         * Prefer explicit [LlmConfig.executionMode]; migrate legacy
         * `kind == LOCAL` / `offlineFallbackEnabled` when still at defaults.
         */
        fun resolveExecutionMode(config: LlmConfig): LlmExecutionMode {
            if (config.kind == LlmProviderKind.LOCAL) {
                return LlmExecutionMode.LOCAL_ONLY
            }
            return when (config.executionMode) {
                LlmExecutionMode.LOCAL_ONLY -> LlmExecutionMode.LOCAL_ONLY
                LlmExecutionMode.CLOUD_ONLY -> LlmExecutionMode.CLOUD_ONLY
                LlmExecutionMode.HYBRID_FALLBACK -> {
                    if (!config.offlineFallbackEnabled) {
                        LlmExecutionMode.CLOUD_ONLY
                    } else {
                        LlmExecutionMode.HYBRID_FALLBACK
                    }
                }
            }
        }
    }
}

@Serializable
data class ChatMessage(
    val role: String,
    val content: String? = null,
    @SerialName("tool_calls") val toolCalls: List<ToolCall>? = null,
    @SerialName("tool_call_id") val toolCallId: String? = null,
    val name: String? = null,
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class ToolCall(
    val id: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS)
    val type: String = "function",
    val function: ToolFunctionCall,
)

@Serializable
data class ToolFunctionCall(
    val name: String,
    val arguments: String,
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class ToolDefinition(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS)
    val type: String = "function",
    val function: ToolFunctionSpec,
)

/** Result of a lightweight LLM endpoint / model connectivity probe. */
sealed class LlmConnectionCheckResult {
    data class Success(val latencyMs: Long) : LlmConnectionCheckResult()

    data class Failure(
        val message: String,
        val httpStatus: Int? = null,
    ) : LlmConnectionCheckResult()
}

@Serializable
data class ToolFunctionSpec(
    val name: String,
    val description: String,
    val parameters: JsonObject,
)

data class LlmRequest(
    val messages: List<ChatMessage>,
    val tools: List<ToolDefinition> = emptyList(),
    val toolChoice: String? = "auto",
)

data class LlmResponse(
    val message: ChatMessage,
    val finishReason: String? = null,
    val rawContent: String? = null,
)

sealed class LlmResult {
    data class Success(val response: LlmResponse) : LlmResult()
    data class Failure(
        val message: String,
        val cause: Throwable? = null,
        val isNetworkError: Boolean = false,
    ) : LlmResult()
}

@Serializable
internal data class ChatCompletionRequest(
    val model: String,
    val messages: List<ChatMessage>,
    val tools: List<ToolDefinition>? = null,
    @SerialName("tool_choice") val toolChoice: JsonElement? = null,
    val temperature: Double? = null,
    @SerialName("max_tokens") val maxTokens: Int? = null,
)

@Serializable
internal data class ChatCompletionResponse(
    val id: String? = null,
    val choices: List<ChatChoice> = emptyList(),
)

@Serializable
internal data class ChatChoice(
    val index: Int = 0,
    val message: ChatMessage,
    @SerialName("finish_reason") val finishReason: String? = null,
)
