package ru.vox.core.llm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import ru.vox.core.debug.VoxDebugLog
import java.io.IOException

/**
 * OpenAI-compatible multimodal `/chat/completions` client for screenshot analysis.
 * Logs latency, HTTP status, and model name only — never image bytes or Base64.
 */
class VisionLlmClient(
    private val config: LlmConfig,
    private val httpClient: OkHttpClient = OpenAiCompatibleProvider.defaultClient(config.timeoutMs),
) {
    sealed class Result {
        data class Success(val analysisText: String, val latencyMs: Long) : Result()
        data class Failure(
            val message: String,
            val code: String? = null,
            val httpStatus: Int? = null,
        ) : Result()
    }

    private val json: Json = OpenAiCompatibleProvider.requestJson()
    private val normalized = LlmConfig.normalize(config)

    suspend fun analyze(
        question: String,
        jpegBase64: String,
        width: Int,
        height: Int,
    ): Result = withContext(Dispatchers.IO) {
        try {
            val prompt = buildPrompt(question, width, height)
            val dataUrl = toJpegDataUrl(jpegBase64)
            val body = VisionChatCompletionRequest(
                model = normalized.model,
                messages = listOf(
                    VisionChatMessage(
                        role = "user",
                        content = listOf(
                            VisionContentPart(type = "text", text = prompt),
                            VisionContentPart(
                                type = "image_url",
                                imageUrl = VisionImageUrl(url = dataUrl, detail = "low"),
                            ),
                        ),
                    ),
                ),
                temperature = normalized.temperature,
            )
            val payload = json.encodeToString(body)
            execute(payload)
        } catch (ioe: IOException) {
            Result.Failure(
                message = ioe.message ?: "Сетевая ошибка",
                code = "vision_network_error",
            )
        } catch (t: Throwable) {
            Result.Failure(
                message = t.message ?: "Vision-запрос не удался",
            )
        }
    }

    private fun execute(payload: String): Result {
        val url = "${normalized.baseUrl}/chat/completions"
        VoxDebugLog.i(TAG, "request model=${normalized.model}")
        val builder = Request.Builder()
            .url(url)
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")

        if (normalized.apiKey.isNotEmpty()) {
            builder.header("Authorization", "Bearer ${normalized.apiKey}")
        }
        normalized.extraHeaders.forEach { (key, value) ->
            builder.header(key, value)
        }

        val startedAt = System.nanoTime()
        return httpClient.newCall(builder.build()).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            val latencyMs = (System.nanoTime() - startedAt) / 1_000_000L
            if (!response.isSuccessful) {
                VoxDebugLog.e(
                    TAG,
                    "HTTP ${response.code} latency=${latencyMs}ms model=${normalized.model}",
                )
                if (response.code == 400 || response.code == 422) {
                    if (looksLikeVisionUnsupported(raw)) {
                        return Result.Failure(
                            message = VISION_UNSUPPORTED_MESSAGE,
                            code = CODE_VISION_UNSUPPORTED,
                            httpStatus = response.code,
                        )
                    }
                }
                return Result.Failure(
                    message = "HTTP ${response.code}",
                    httpStatus = response.code,
                )
            }
            val parsed = runCatching {
                json.decodeFromString<VisionChatCompletionResponse>(raw)
            }.getOrElse {
                VoxDebugLog.e(
                    TAG,
                    "parse failed HTTP ${response.code} latency=${latencyMs}ms model=${normalized.model}",
                )
                return Result.Failure(
                    message = "Не удалось разобрать ответ vision-модели",
                    httpStatus = response.code,
                )
            }
            val analysis = extractAssistantText(parsed.choices.firstOrNull()?.message?.content)
            if (analysis.isNullOrBlank()) {
                VoxDebugLog.e(
                    TAG,
                    "empty content HTTP ${response.code} latency=${latencyMs}ms model=${normalized.model}",
                )
                return Result.Failure(
                    message = "Пустой ответ vision-модели",
                    httpStatus = response.code,
                )
            }
            VoxDebugLog.i(
                TAG,
                "HTTP ${response.code} latency=${latencyMs}ms model=${normalized.model}",
            )
            Result.Success(analysisText = analysis, latencyMs = latencyMs)
        }
    }

    companion object {
        private const val TAG = "VisionLLM"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        const val CODE_VISION_UNSUPPORTED = "vision_model_unsupported"
        const val VISION_UNSUPPORTED_MESSAGE =
            "Модель не поддерживает изображения. Укажите vision-модель в Настройках → Vision-фоллбэк."

        internal fun buildPrompt(question: String, width: Int, height: Int): String {
            val q = question.trim()
            return "$q\nScreen size: ${width}x${height} pixels. Return compact text: visible UI labels and approximate tap coordinates (x,y) in screen pixels when relevant. No markdown dump."
        }

        internal fun toJpegDataUrl(jpegBase64: String): String {
            val trimmed = jpegBase64.trim()
            return if (trimmed.startsWith("data:", ignoreCase = true)) {
                trimmed
            } else {
                "data:image/jpeg;base64,$trimmed"
            }
        }

        internal fun looksLikeVisionUnsupported(raw: String): Boolean {
            val lower = raw.lowercase()
            if (lower.isBlank()) return false
            val mentionsImage = IMAGE_HINTS.any { lower.contains(it) }
            val mentionsUnsupported = UNSUPPORTED_HINTS.any { lower.contains(it) }
            return mentionsImage && mentionsUnsupported
        }

        internal fun extractAssistantText(content: JsonElement?): String? {
            if (content == null || content is JsonNull) return null
            return when (content) {
                is JsonPrimitive -> content.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                is JsonArray -> content.mapNotNull { part ->
                    when (part) {
                        is JsonPrimitive -> part.contentOrNull
                        is JsonObject -> {
                            val type = (part["type"] as? JsonPrimitive)?.contentOrNull
                            val text = (part["text"] as? JsonPrimitive)?.contentOrNull
                            if (type == null || type == "text") text else null
                        }
                        else -> null
                    }
                }.joinToString("\n").trim().takeIf { it.isNotEmpty() }
                else -> null
            }
        }

        private val IMAGE_HINTS = listOf(
            "image",
            "image_url",
            "multimodal",
            "vision",
            "screenshot",
        )

        private val UNSUPPORTED_HINTS = listOf(
            "unsupported",
            "not support",
            "does not support",
            "doesn't support",
            "do not support",
            "cannot process",
            "can't process",
            "invalid content",
            "unknown variant",
            "expected a string",
            "must be a string",
            "не поддерж",
        )
    }
}

/**
 * Resolves a dedicated vision endpoint on top of the main LLM config.
 * Blank / whitespace vision fields fall back to [main]; a non-blank URL sets [LlmProviderKind.CUSTOM_OPENAI].
 */
object VisionLlmConfigResolver {
    fun resolve(
        main: LlmConfig,
        visionBaseUrl: String?,
        visionModel: String?,
        visionApiKey: String?,
    ): LlmConfig {
        val urlOverride = visionBaseUrl?.trim().orEmpty()
        val modelOverride = visionModel?.trim().orEmpty()
        val keyOverride = visionApiKey?.trim().orEmpty()
        val overriddenUrl = urlOverride.isNotEmpty()
        return main.copy(
            kind = if (overriddenUrl) LlmProviderKind.CUSTOM_OPENAI else main.kind,
            baseUrl = if (overriddenUrl) urlOverride else main.baseUrl,
            model = if (modelOverride.isNotEmpty()) modelOverride else main.model,
            apiKey = if (keyOverride.isNotEmpty()) keyOverride else main.apiKey,
        )
    }
}
