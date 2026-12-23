package ru.vox.core.llm

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/**
 * OpenAI-compatible multimodal chat completion request.
 * Kept separate from [ChatMessage] so the agent text path stays unchanged.
 */
@Serializable
internal data class VisionChatCompletionRequest(
    val model: String,
    val messages: List<VisionChatMessage>,
    val temperature: Double? = null,
    @SerialName("max_tokens") val maxTokens: Int? = null,
)

@Serializable
internal data class VisionChatMessage(
    val role: String,
    val content: List<VisionContentPart>,
)

@Serializable
internal data class VisionContentPart(
    val type: String,
    val text: String? = null,
    @SerialName("image_url") val imageUrl: VisionImageUrl? = null,
)

@Serializable
internal data class VisionImageUrl(
    val url: String,
    val detail: String = "low",
)

@Serializable
internal data class VisionChatCompletionResponse(
    val choices: List<VisionChatChoice> = emptyList(),
)

@Serializable
internal data class VisionChatChoice(
    val index: Int = 0,
    val message: VisionAssistantMessage = VisionAssistantMessage(),
    @SerialName("finish_reason") val finishReason: String? = null,
)

@Serializable
internal data class VisionAssistantMessage(
    val role: String? = null,
    val content: JsonElement? = null,
)
