package ru.vox.core.llm

/**
 * Clean stub for on-device inference (MNN-LLM or llama.cpp JNI).
 * Replace [complete] / [warmUp] with native bindings when weights are packaged.
 */
class LocalLlmStubProvider(
    override val id: String = "local-stub",
) : LocalLlmProvider {

    @Volatile
    override var isReady: Boolean = false
        private set

    override suspend fun warmUp(): Boolean {
        // Placeholder: load Parakeet / GigaAM / MNN-LLM weights here.
        isReady = true
        return true
    }

    override suspend fun complete(request: LlmRequest): LlmResult {
        if (!isReady) {
            warmUp()
        }
        return LlmResult.Failure(
            message = "Локальная модель ещё не подключена. Добавьте MNN-LLM или llama.cpp JNI.",
            isNetworkError = false,
        )
    }
}
