package ru.vox.core.llm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.vox.core.debug.VoxDebugLog

/**
 * [LocalLlmProvider] backed by an [OnDeviceLlmEngine].
 * Injects a compact tool prompt and parses `<tool_call>` tags into [ToolCall]s.
 */
class OnDeviceLlmProvider(
    private val engine: OnDeviceLlmEngine,
    private val modelPathProvider: () -> String?,
    private val optionsProvider: () -> OnDeviceGenerateOptions = {
        OnDeviceGenerateOptions.sanitized()
    },
    private val localeTagProvider: () -> String = { "ru" },
    private val missingModelMessage: () -> String = {
        "Local model is not downloaded or selected. Open Settings → On-device LLM to download or import a model."
    },
    override val id: String = "on-device-${engine.engineId}",
) : LocalLlmProvider {

    @Volatile
    override var isReady: Boolean = false
        private set

    override suspend fun warmUp(): Boolean = withContext(Dispatchers.Default) {
        val path = modelPathProvider()
        if (path.isNullOrBlank()) {
            isReady = false
            return@withContext false
        }
        val ok = engine.ensureLoaded(path, optionsProvider())
        isReady = ok
        ok
    }

    override suspend fun complete(request: LlmRequest): LlmResult = withContext(Dispatchers.Default) {
        val path = modelPathProvider()
        if (path.isNullOrBlank()) {
            return@withContext LlmResult.Failure(
                message = missingModelMessage(),
                isNetworkError = false,
            )
        }
        val options = optionsProvider()
        if (!engine.ensureLoaded(path, options)) {
            return@withContext LlmResult.Failure(
                message = engine.lastError ?: missingModelMessage(),
                isNetworkError = false,
            )
        }
        isReady = true

        val prompt = OnDevicePromptBuilder.buildPrompt(
            messages = request.messages,
            tools = request.tools,
            localeTag = localeTagProvider(),
        )
        when (val generated = engine.generate(prompt, options)) {
            is OnDeviceGenerateResult.Failure -> {
                VoxDebugLog.e(TAG, "on-device generate failed: ${generated.message}")
                if (generated.isOutOfMemory) {
                    runCatching { engine.unload() }
                    isReady = false
                }
                LlmResult.Failure(
                    message = generated.message,
                    cause = generated.cause,
                    isNetworkError = false,
                )
            }
            is OnDeviceGenerateResult.Success -> {
                val parsed = OnDeviceToolCallParser.parse(generated.text)
                val message = ChatMessage(
                    role = "assistant",
                    content = parsed.remainingText.ifBlank {
                        if (parsed.toolCalls.isEmpty()) generated.text else null
                    },
                    toolCalls = parsed.toolCalls.takeIf { it.isNotEmpty() },
                )
                LlmResult.Success(
                    LlmResponse(
                        message = message,
                        finishReason = if (parsed.toolCalls.isNotEmpty()) "tool_calls" else "stop",
                        rawContent = generated.text,
                    ),
                )
            }
        }
    }

    companion object {
        private const val TAG = "OnDeviceLlm"
    }
}
