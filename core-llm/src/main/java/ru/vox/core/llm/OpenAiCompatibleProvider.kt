package ru.vox.core.llm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * OpenAI-compatible `/v1/chat/completions` client.
 * Works with DeepSeek, OpenRouter, Groq, OpenAI, Ollama, vLLM, etc.
 */
class OpenAiCompatibleProvider(
    private val config: LlmConfig,
    private val httpClient: OkHttpClient = defaultClient(config.timeoutMs),
    private val providerId: String = "openai-compatible",
) : LlmProvider {

    override val id: String = providerId

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
        explicitNulls = false
    }

    private val normalized = LlmConfig.normalize(config)

    override suspend fun complete(request: LlmRequest): LlmResult = withContext(Dispatchers.IO) {
        try {
            val body = ChatCompletionRequest(
                model = normalized.model,
                messages = request.messages,
                tools = request.tools.takeIf { it.isNotEmpty() },
                toolChoice = request.toolChoice?.let { JsonPrimitive(it) },
                temperature = normalized.temperature,
            )
            val payload = json.encodeToString(body)
            val builder = Request.Builder()
                .url("${normalized.baseUrl}/chat/completions")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")

            if (normalized.apiKey.isNotEmpty()) {
                builder.header("Authorization", "Bearer ${normalized.apiKey}")
            }
            normalized.extraHeaders.forEach { (key, value) ->
                builder.header(key, value)
            }

            httpClient.newCall(builder.build()).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext LlmResult.Failure(
                        message = "HTTP ${response.code}: ${raw.take(500)}",
                        isNetworkError = response.code in 500..599 || response.code == 408 || response.code == 429,
                    )
                }
                val parsed = json.decodeFromString<ChatCompletionResponse>(raw)
                val choice = parsed.choices.firstOrNull()
                    ?: return@withContext LlmResult.Failure("Empty choices in response")
                val merged = ToolCallParser.mergeNativeAndFallback(choice.message)
                LlmResult.Success(
                    LlmResponse(
                        message = merged,
                        finishReason = choice.finishReason,
                        rawContent = choice.message.content,
                    ),
                )
            }
        } catch (ioe: IOException) {
            LlmResult.Failure(
                message = ioe.message ?: "Network error",
                cause = ioe,
                isNetworkError = true,
            )
        } catch (t: Throwable) {
            LlmResult.Failure(
                message = t.message ?: "LLM request failed",
                cause = t,
                isNetworkError = false,
            )
        }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultClient(timeoutMs: Long): OkHttpClient =
            OkHttpClient.Builder()
                .connectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                .writeTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                .callTimeout(timeoutMs + 5_000L, TimeUnit.MILLISECONDS)
                .build()

        fun forDeepSeek(apiKey: String, model: String = LlmConfig.DEFAULT_DEEPSEEK_MODEL): OpenAiCompatibleProvider =
            OpenAiCompatibleProvider(
                config = LlmConfig(
                    kind = LlmProviderKind.DEEPSEEK,
                    baseUrl = LlmConfig.DEFAULT_DEEPSEEK_BASE_URL,
                    model = model,
                    apiKey = apiKey,
                ),
                providerId = "deepseek",
            )
    }
}
