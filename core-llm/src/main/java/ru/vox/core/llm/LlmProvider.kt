package ru.vox.core.llm

/**
 * Unified LLM provider contract used by the agent orchestrator.
 */
interface LlmProvider {
    val id: String

    suspend fun complete(request: LlmRequest): LlmResult
}

/**
 * Marker for on-device providers (MNN-LLM / llama.cpp JNI).
 * Implementations should load weights asynchronously and report readiness.
 */
interface LocalLlmProvider : LlmProvider {
    val isReady: Boolean

    suspend fun warmUp(): Boolean
}
