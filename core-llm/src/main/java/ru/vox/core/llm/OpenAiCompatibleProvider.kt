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
import ru.vox.core.debug.VoxDebugLog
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

    private val json = requestJson()

    private val normalized = LlmConfig.normalize(config)

    override suspend fun complete(request: LlmRequest): LlmResult = withContext(Dispatchers.IO) {
        try {
            val primary = executeRequest(request)
            // Some OpenAI-compatible endpoints reject tool_choice="required" with HTTP 400.
            // Fall back once to "auto" so the corrective retry still runs.
            if (
                primary is LlmResult.Failure &&
                request.toolChoice == "required" &&
                primary.message.startsWith("HTTP 400")
            ) {
                VoxDebugLog.w(
                    TAG,
                    "tool_choice=required rejected (HTTP 400); retrying with tool_choice=auto",
                )
                return@withContext executeRequest(request.copy(toolChoice = "auto"))
            }
            primary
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

    private fun executeRequest(request: LlmRequest): LlmResult {
        val body = ChatCompletionRequest(
            model = normalized.model,
            messages = request.messages,
            tools = request.tools.takeIf { it.isNotEmpty() },
            toolChoice = request.toolChoice?.let { JsonPrimitive(it) },
            temperature = normalized.temperature,
        )
        val payload = json.encodeToString(body)
        return executeChatCompletions(payload)
    }

    /**
     * Lightweight probe: POST `/chat/completions` with `max_tokens = 1` and a single
     * `"ping"` user message (no tools). Verifies Base URL, API key, and model name.
     */
    suspend fun testConnection(): LlmConnectionCheckResult = withContext(Dispatchers.IO) {
        val startedAt = System.nanoTime()
        try {
            val body = ChatCompletionRequest(
                model = normalized.model,
                messages = listOf(ChatMessage(role = "user", content = "ping")),
                maxTokens = 1,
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
                val latencyMs = (System.nanoTime() - startedAt) / 1_000_000L
                if (!response.isSuccessful) {
                    return@withContext LlmConnectionCheckResult.Failure(
                        message = humanizeHttpError(response.code, raw),
                        httpStatus = response.code,
                    )
                }
                LlmConnectionCheckResult.Success(latencyMs = latencyMs)
            }
        } catch (ioe: IOException) {
            LlmConnectionCheckResult.Failure(
                message = "Сетевая ошибка: ${ioe.message ?: "таймаут или нет соединения"}",
            )
        } catch (t: Throwable) {
            LlmConnectionCheckResult.Failure(
                message = t.message ?: "Проверка соединения не удалась",
            )
        }
    }

    private fun executeChatCompletions(payload: String): LlmResult {
        val url = "${normalized.baseUrl}/chat/completions"
        VoxDebugLog.i(
            TAG,
            "request provider=$providerId model=${normalized.model} url=$url",
        )
        val builder = Request.Builder()
            .url(url)
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")

        if (normalized.apiKey.isNotEmpty()) {
            builder.header("Authorization", "Bearer ${normalized.apiKey}")
        }
        // Header values (incl. API keys) are never written to VoxDebugLog.
        normalized.extraHeaders.forEach { (key, value) ->
            builder.header(key, value)
        }

        val startedAt = System.nanoTime()
        return httpClient.newCall(builder.build()).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            val latencyMs = (System.nanoTime() - startedAt) / 1_000_000L
            if (!response.isSuccessful) {
                val snippet = raw.replace('\n', ' ').trim().take(200)
                VoxDebugLog.e(
                    TAG,
                    "HTTP ${response.code} latency=${latencyMs}ms body=$snippet",
                )
                return LlmResult.Failure(
                    message = "HTTP ${response.code}: ${raw.take(500)}",
                    isNetworkError = response.code in 500..599 || response.code == 408 || response.code == 429,
                )
            }
            val parsed = json.decodeFromString<ChatCompletionResponse>(raw)
            val choice = parsed.choices.firstOrNull()
                ?: return LlmResult.Failure("Empty choices in response").also {
                    VoxDebugLog.e(TAG, "empty choices latency=${latencyMs}ms")
                }
            val merged = ToolCallParser.mergeNativeAndFallback(choice.message)
            val toolNames = merged.toolCalls.orEmpty().map { it.function.name }
            VoxDebugLog.i(
                TAG,
                "HTTP ${response.code} latency=${latencyMs}ms tools=$toolNames",
            )
            LlmResult.Success(
                LlmResponse(
                    message = merged,
                    finishReason = choice.finishReason,
                    rawContent = choice.message.content,
                ),
            )
        }
    }

    companion object {
        private const val TAG = "LLM"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        /** Shared request encoder: defaults (e.g. tools[].type) must be present; nulls omitted. */
        internal fun requestJson(): Json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            explicitNulls = false
        }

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

        internal fun humanizeHttpError(code: Int, raw: String): String {
            val snippet = raw.replace('\n', ' ').trim().take(200)
            val hint = when (code) {
                401, 403 -> "неверный API-ключ или нет доступа"
                404 -> "неверный Base URL или модель не найдена"
                422 -> "неверные параметры запроса (модель или тело)"
                in 500..599 -> "ошибка сервера провайдера"
                else -> null
            }
            return buildString {
                append("HTTP $code")
                if (hint != null) append(": $hint")
                if (snippet.isNotEmpty()) {
                    if (hint != null) append(" / ") else append(": ")
                    append(snippet)
                }
            }
        }
    }
}
